package com.sehatii.scheduling.internal.application;

import com.sehatii.identity.OtpChallengeStarted;
import com.sehatii.identity.OtpService;
import com.sehatii.identity.PatientProfileView;
import com.sehatii.identity.PatientProfiles;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.scheduling.internal.persistence.AppointmentLinkStore;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * EP-019, the guest manage gate's start (SQ-03; FL-04; S4-16; module map 1.2, section 5). The token is scheduling's;
 * the OTP is identity's (S5-03):
 * <ol>
 *   <li>the field: {@code token} REQUIRED;</li>
 *   <li>the token alone authorizes (OWN-08): its MANAGE link must exist and not be revoked (a manage token never
 *       expires, S5-24), otherwise 404 LINK_INVALID;</li>
 *   <li>the phone of the appointment's patient profile, through IF-03, never the guest-phone column (finding 5);</li>
 *   <li>IF-04 with the appointment as the context: BR-04's limits for that phone (429), OT-05 on that appointment's
 *       open codes, a new challenge, and the SMS in the request's language (CV-13).</li>
 * </ol>
 * The limits come after the token because they need its phone. Identity's calls run inside this transaction (module
 * map 6).
 */
@Service
public class ManageGateService {

    /** The detail every LINK_INVALID carries (contract 1.1). */
    static final String LINK_INVALID_DETAIL = "Token unknown, used or expired";

    private static final Logger log = LoggerFactory.getLogger(ManageGateService.class);

    private final AppointmentLinkStore links;
    private final PatientProfiles profiles;
    private final OtpService otp;

    ManageGateService(AppointmentLinkStore links, PatientProfiles profiles, OtpService otp) {
        this.links = links;
        this.profiles = profiles;
        this.otp = otp;
    }

    /** EP-019: the challenge whose code went to the booking's phone. */
    @Transactional
    public OtpChallengeStarted start(String token, String language) {
        if (token == null || token.isBlank()) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("token", ErrorCode.REQUIRED)));
        }
        AppointmentLinkStore.Link link = links.findByHash(LinkTokens.hashOf(token))
                .orElseThrow(() -> linkInvalid(null));
        if (!"MANAGE".equals(link.kind())) {
            throw linkInvalid(link.kind());
        }
        if (link.revokedAt() != null) {
            throw linkInvalid("MANAGE");
        }
        // manage links are a guest booking's (log 4.2; S5-12 A): the guest profile holds the phone
        Optional<String> phone = profiles.profiles(List.of(link.patientProfileId())).stream()
                .filter(p -> "GUEST".equals(p.kind()))
                .map(PatientProfileView::phone)
                .filter(p -> p != null)
                .findFirst();
        if (phone.isEmpty()) {
            log.warn("Manage gate (EP-019): appointment {} has a manage link but no guest phone", link.appointmentId());
            throw linkInvalid("MANAGE");
        }
        OtpChallengeStarted started = otp.startGuestManage(phone.get(), link.appointmentId(), language);
        log.info("Manage gate (EP-019): a code was sent for appointment {}", link.appointmentId());
        return started;
    }

    /** 404 LINK_INVALID with {@code params.kind}: null when the token matches nothing, otherwise the link's kind. */
    static CodedException linkInvalid(String kind) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("kind", kind);
        return CodedException.of(ErrorCode.LINK_INVALID, LINK_INVALID_DETAIL, params);
    }
}
