package com.sehatii.notification.internal.sms;

import com.sehatii.shared.Clock;
import com.sehatii.shared.SmsGateway;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * IF-17's v1 implementation, the simulated SMS adapter (log 9.7; S5-20 A; S5-06 exception 4; security summary 1.2,
 * sections 5 and 7; guide section 17). A sent message goes into a bounded list in memory, the last {@link #KEPT}
 * messages, with ids from a counter so EP-021's {@code afterId} works. Nothing is written to the database or sent
 * anywhere, and a restart clears the list.
 *
 * <p><b>The log line.</b> Log 9.7 allows one log line with the text (the OTP code) in the development profile only:
 * {@code sehatii.sms.log-text: true} is set in {@code application-dev.yml} and nowhere else. Every other profile
 * logs the message's id and length only, never the phone or the text (log 16.9; T-9003).
 */
@Component
public class SimulatedSmsGateway implements SmsGateway {

    private static final Logger log = LoggerFactory.getLogger(SimulatedSmsGateway.class);

    /** Security summary 1.2, section 7: "the last 500 messages in memory". */
    public static final int KEPT = 500;
    /** Contract 1.1, {@code SimulatedSms.text}: at most 500 characters. */
    public static final int MAX_TEXT = 500;
    /** E.164 (contract 1.1, {@code PhoneE164}); BR-03's normalization happens before IF-17 is called. */
    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{6,14}$");

    /** One simulated message, as EP-021 shows it. */
    public record Message(long id, Instant at, String phone, String text) {
    }

    private final Clock clock;
    private final boolean logText;
    private final Deque<Message> messages = new ArrayDeque<>();
    private long lastId;

    SimulatedSmsGateway(Clock clock, @Value("${sehatii.sms.log-text:false}") boolean logText) {
        this.clock = clock;
        this.logText = logText;
    }

    @Override
    public void send(String phoneE164, String text) {
        if (phoneE164 == null || !E164.matcher(phoneE164).matches()) {
            throw new IllegalArgumentException("IF-17 needs an E.164 phone");
        }
        if (text == null || text.isEmpty() || text.length() > MAX_TEXT) {
            throw new IllegalArgumentException("IF-17 needs a text of 1 to " + MAX_TEXT + " characters");
        }
        Message message;
        synchronized (messages) {
            // CV-05: instants go out truncated to seconds.
            message = new Message(++lastId, clock.now().truncatedTo(ChronoUnit.SECONDS), phoneE164, text);
            messages.addFirst(message);
            while (messages.size() > KEPT) {
                messages.removeLast();
            }
        }
        if (logText) {
            // The development profile's one line with the text (log 9.7); never in test or demo.
            log.info("Simulated SMS {} to {}: {}", message.id(), phoneE164, text);
        } else {
            log.info("Simulated SMS {} stored ({} characters)", message.id(), text.length());
        }
    }

    /**
     * The newest messages first, at most {@code limit}: those with an id above {@code afterId} when it's given, and
     * only those to {@code phone} when it's given.
     */
    public List<Message> newestFirst(Long afterId, String phone, int limit) {
        List<Message> found = new ArrayList<>();
        synchronized (messages) {
            Iterator<Message> newest = messages.iterator();
            while (newest.hasNext() && found.size() < limit) {
                Message message = newest.next();
                if (afterId != null && message.id() <= afterId) {
                    break;
                }
                if (phone == null || phone.equals(message.phone())) {
                    found.add(message);
                }
            }
        }
        return found;
    }

    /** EP-022: empties the list. The counter goes on, so a client polling with {@code afterId} misses nothing new. */
    public void clear() {
        synchronized (messages) {
            messages.clear();
        }
    }
}
