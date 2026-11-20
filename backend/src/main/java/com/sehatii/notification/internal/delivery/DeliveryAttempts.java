package com.sehatii.notification.internal.delivery;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.AccountView;
import com.sehatii.notification.internal.mail.EmailSender;
import com.sehatii.shared.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * One attempt at one delivery: JB-01's per-row procedure (job catalog 1.1; state diagrams 1.3, DV-02 to DV-04;
 * S5-32 B). The handler of an event calls it once, right after DV-01, for the first attempt; the delivery dispatcher
 * JB-01 calls it for each due row, for the retries.
 * <ol>
 *   <li><b>Claim</b>: the row gets a 2-minute lease, or the attempt stops because someone else has it or it's
 *       done.</li>
 *   <li><b>Render</b>: the address read now through IF-01, the link's token minted now through IF-06 (S5-02 B), the
 *       text in the row's language.</li>
 *   <li><b>Send</b> through the mail sender.</li>
 *   <li><b>Record</b>: SENT (DV-02); or one more attempt and the next one 1, 5 or 30 minutes after the first, second
 *       or third failure (DV-03); or FAILED after the fourth (DV-04).</li>
 * </ol>
 * It never throws: a render error (an account or a link gone, a template it doesn't know) is a failed attempt like a
 * send error, as job catalog 1.1 says. {@code last_error} and the log get the error's type only, never an address, a
 * token or a library message, which can carry either (log 16.9).
 */
@Component
public class DeliveryAttempts {

    private static final Logger log = LoggerFactory.getLogger(DeliveryAttempts.class);

    /** S5-32 B: four attempts in all. */
    static final int MAX_ATTEMPTS = 4;
    /** S5-32 B, CN6-10: after the first, second and third failure. */
    static final List<Duration> RETRY_DELAYS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
            Duration.ofMinutes(30));
    /** Job catalog 1.1, JB-01 step 1. */
    static final Duration LEASE = Duration.ofMinutes(2);

    private final DeliveryStore deliveries;
    private final AccountDirectory directory;
    private final AccountLinks links;
    private final EmailSender email;
    private final Clock clock;
    private final String linksBaseUrl;

    DeliveryAttempts(DeliveryStore deliveries, AccountDirectory directory, AccountLinks links, EmailSender email,
            Clock clock, @Value("${sehatii.links.base-url}") String linksBaseUrl) {
        this.deliveries = deliveries;
        this.directory = directory;
        this.links = links;
        this.email = email;
        this.clock = clock;
        this.linksBaseUrl = linksBaseUrl;
    }

    /** One attempt at this delivery, if it's due and nobody else has it. */
    public void attempt(long deliveryId) {
        Instant now = clock.now();
        if (!deliveries.claim(deliveryId, now, now.plus(LEASE))) {
            return;
        }
        DeliveryStore.Row row = deliveries.read(deliveryId).orElse(null);
        if (row == null) {
            return;
        }
        try {
            send(row);
        } catch (RuntimeException e) {
            recordFailure(row, e);
            return;
        }
        deliveries.recordSent(row.id(), row.attempts(), clock.now());
        log.info("Delivery {} ({}) sent at attempt {}", row.id(), row.templateKey(), row.attempts() + 1);
    }

    private void send(DeliveryStore.Row row) {
        if (!AccountEmails.EMAIL_VERIFICATION.equals(row.templateKey()) || !"ACCOUNT".equals(row.recipientKind())
                || row.linkId() == null) {
            throw new RenderException("no template for " + row.templateKey() + " to " + row.recipientKind());
        }
        AccountView account = directory.accounts(List.of(row.recipientId())).stream().findFirst()
                .orElseThrow(() -> new RenderException("the recipient account is gone"));
        String token;
        try {
            token = links.mint(row.linkId());
        } catch (IllegalStateException e) {
            throw new RenderException("the link isn't live (used, invalidated, expired or gone)");
        }
        AccountEmails.Rendered message = AccountEmails.emailVerification(row.language(), account.firstName(),
                AccountEmails.verificationUrl(linksBaseUrl, token));
        email.send(account.email(), message.subject(), message.text(), message.html());
    }

    private void recordFailure(DeliveryStore.Row row, RuntimeException e) {
        Instant now = clock.now();
        String error = e instanceof RenderException ? "render: " + e.getMessage() : e.getClass().getName();
        int made = row.attempts() + 1;
        if (made >= MAX_ATTEMPTS) {
            deliveries.recordFailed(row.id(), row.attempts(), error, now);
            log.warn("Delivery {} ({}) failed for good at attempt {} ({})", row.id(), row.templateKey(), made,
                    e.getClass().getName());
        } else {
            deliveries.recordRetry(row.id(), row.attempts(), now.plus(RETRY_DELAYS.get(made - 1)), error, now);
            log.warn("Delivery {} ({}) attempt {} failed ({}); due again in {}", row.id(), row.templateKey(), made,
                    e.getClass().getName(), RETRY_DELAYS.get(made - 1));
        }
    }

    /** A render error: the message can't be built. Its text is ours and holds no personal data. */
    static final class RenderException extends RuntimeException {
        RenderException(String message) {
            super(message);
        }
    }
}
