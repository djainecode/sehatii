package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.ChannelChoices;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.scheduling.internal.application.AppointmentView.AppointmentDoctor;
import com.sehatii.scheduling.internal.application.AppointmentView.AppointmentOffering;
import com.sehatii.scheduling.internal.application.AppointmentView.AppointmentType;
import com.sehatii.scheduling.internal.application.AppointmentView.Cancellation;
import com.sehatii.scheduling.internal.application.AppointmentView.CodeLabel;
import com.sehatii.scheduling.internal.application.AppointmentView.GeoPoint;
import com.sehatii.scheduling.internal.application.AppointmentView.MovedTo;
import com.sehatii.scheduling.internal.application.AppointmentView.PatientActions;
import com.sehatii.scheduling.internal.application.AppointmentView.PatientBlockedReasons;
import com.sehatii.scheduling.internal.application.AppointmentView.PublicAddress;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentActions;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.shared.AppointmentSms;
import com.sehatii.shared.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the patient's view of an appointment (contract 1.1, {@code Appointment}) and the channels a booking's
 * messages will use ({@code channelsUsed}), outside the booking's lock: EP-110 calls it after the booking commits.
 * The policies and the actions are as in force now, read through IF-07 (S9-31 A: {@link AppointmentActions}).
 */
@Service
public class AppointmentViews {

    private final AppointmentRepository appointments;
    private final PracticeQuery practice;
    private final ReferenceData reference;
    private final AccountDirectory accounts;
    private final AppointmentSms appointmentSms;
    private final Clock clock;

    AppointmentViews(AppointmentRepository appointments, PracticeQuery practice, ReferenceData reference,
            AccountDirectory accounts, AppointmentSms appointmentSms, Clock clock) {
        this.appointments = appointments;
        this.practice = practice;
        this.reference = reference;
        this.accounts = accounts;
        this.appointmentSms = appointmentSms;
        this.clock = clock;
    }

    /** The patient's view, with labels in {@code language} (ar, fr or en). */
    @Transactional(readOnly = true)
    public AppointmentView forPatient(long appointmentId, String language) {
        Appointment a = appointments.findById(appointmentId)
                .orElseThrow(() -> new IllegalStateException("no appointment " + appointmentId));
        return view(a, language);
    }

    /**
     * The patient's view of a loaded appointment: EP-113 and EP-114 load it first, to check who may see it. Public, so
     * a call from another bean goes through the proxy.
     */
    public AppointmentView view(Appointment a, String language) {
        OfferingFacts offering = practice.offering(a.getOfferingId())
                .orElseThrow(() -> new IllegalStateException("no offering " + a.getOfferingId()));
        DoctorCard card = practice.doctorCards(List.of(a.getDoctorId())).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("no doctor " + a.getDoctorId()));

        String specialty = reference.labels(ReferenceKind.SPECIALTY, List.of(card.specialtyCode()), language)
                .getOrDefault(card.specialtyCode(), card.specialtyCode());
        String photo = card.photoVersion() == null ? null
                : "/api/v1/doctors/" + card.slug() + "/photo?v=" + card.photoVersion();
        AppointmentDoctor doctor = new AppointmentDoctor(card.slug(), card.firstName(), card.familyName(), specialty,
                photo, card.publicPhone());

        PublicAddress address = null;
        if (offering.addressLine() != null && offering.lat() != null && offering.lng() != null) {
            Map<String, String> wilaya = reference.labels(ReferenceKind.WILAYA, List.of(offering.wilayaCode()),
                    language);
            Map<String, String> commune = reference.labels(ReferenceKind.COMMUNE, List.of(offering.communeCode()),
                    language);
            address = new PublicAddress(offering.addressLine(),
                    new CodeLabel(offering.wilayaCode(), wilaya.getOrDefault(offering.wilayaCode(), offering.wilayaCode())),
                    new CodeLabel(offering.communeCode(),
                            commune.getOrDefault(offering.communeCode(), offering.communeCode())),
                    new GeoPoint(offering.lat().doubleValue(), offering.lng().doubleValue()));
        }

        AppointmentType type = a.getConsultationTypeId() == null ? null
                : new AppointmentType(a.getConsultationTypeId(), a.getConsultationTypeName(), a.getDurationMinutes(),
                        a.getBookedPrice());
        AppointmentActions.ForPatient actions = AppointmentActions.forPatient(a.getStatus(), a.getStartAt(),
                a.getAttendanceConfirmedAt(), offering.cancellationWindowHours(), offering.modificationPolicy(),
                clock.now());

        return new AppointmentView(a.getId(), a.getStatus().name(), a.getStartAt(), a.getEndAt(), doctor,
                new AppointmentOffering(offering.offeringId(), offering.type(), address), type, a.getPatientAddress(),
                a.getAttendanceConfirmedAt(),
                new PatientActions(actions.cancel(), actions.reschedule(), actions.confirmAttendance()),
                new PatientBlockedReasons(actions.cancelBlocked(), actions.rescheduleBlocked(),
                        actions.confirmAttendanceBlocked()),
                actions.lateIfCancelledNow(), offering.cancellationWindowHours(), offering.modificationPolicy(),
                cancellation(a), a.getCreatedAt());
    }

    /**
     * BR-22 for an account's booking, as S9-32 B reads it: IN_APP always; EMAIL when the doctor allows it, the
     * patient's choice is on and the email is verified (an unverified email receives only the verification email:
     * log 4.7, notification catalog 1.1 section 1; slice 9's D1 added the verified check); SMS when both sides allow it
     * and appointment SMS is switched on ({@link AppointmentSms}, off while cut-list item 7 holds). In the order
     * IN_APP, EMAIL, SMS. Notification's channel rule applies the same conditions when it writes the messages.
     */
    @Transactional(readOnly = true)
    public List<String> channelsForAccount(long doctorId, long accountId) {
        DoctorFacts doctor = practice.doctor(doctorId)
                .orElseThrow(() -> new IllegalStateException("no doctor " + doctorId));
        ChannelChoices choices = accounts.channelChoices(List.of(accountId)).stream().findFirst()
                .orElse(new ChannelChoices(accountId, true, true, false));
        List<String> channels = new ArrayList<>();
        channels.add("IN_APP");
        if (doctor.allowedEmail() && choices.emailEnabled() && choices.emailVerified()) {
            channels.add("EMAIL");
        }
        if (appointmentSms.enabled() && doctor.allowedSms() && choices.smsEnabled()) {
            channels.add("SMS");
        }
        return channels;
    }

    /**
     * BR-22 for a guest's booking, as S9-32 B reads it: no IN_APP (a guest has no account); EMAIL when an email was
     * given and the doctor allows it; SMS when the doctor allows it and appointment SMS is switched on. In the order
     * EMAIL, SMS; empty is SHR-04's "no other message" warning (FR-NTF-12).
     */
    @Transactional(readOnly = true)
    public List<String> channelsForGuest(long doctorId, boolean hasEmail) {
        DoctorFacts doctor = practice.doctor(doctorId)
                .orElseThrow(() -> new IllegalStateException("no doctor " + doctorId));
        List<String> channels = new ArrayList<>();
        if (hasEmail && doctor.allowedEmail()) {
            channels.add("EMAIL");
        }
        if (appointmentSms.enabled() && doctor.allowedSms()) {
            channels.add("SMS");
        }
        return channels;
    }

    /** The doctor of an appointment. */
    @Transactional(readOnly = true)
    public long doctorOf(long appointmentId) {
        return appointments.findById(appointmentId).map(Appointment::getDoctorId)
                .orElseThrow(() -> new IllegalStateException("no appointment " + appointmentId));
    }

    /** The cancellation block, for the patient's and the doctor's views alike (null unless cancelled). */
    public Cancellation cancellation(Appointment a) {
        if (a.getCancelledAt() == null) {
            return null;
        }
        MovedTo movedTo = a.getReplacedByAppointmentId() == null ? null
                : appointments.findById(a.getReplacedByAppointmentId())
                        .map(n -> new MovedTo(n.getId(), n.getStartAt(), n.getEndAt())).orElse(null);
        // BR-38: the patient sees the doctor's written reason; never an admin's
        String reason = "DOCTOR".equals(a.getCancelledBy()) ? a.getCancelReason() : null;
        return new Cancellation(a.getCancelledBy(), a.getCancelReasonKind(), reason,
                Boolean.TRUE.equals(a.getCancelLate()), movedTo);
    }
}
