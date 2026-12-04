package com.sehatii.practitioner.internal.query;

/**
 * The offering's SQL rules that IF-07's reads and slice 4's practice services share, so each has one copy: FR-OFF-14's
 * live offering and the type order. Both read an offering {@code o}; LIVE also its doctor {@code d}.
 */
public final class OfferingSql {

    /** The type order of the offerings (CABINET, CLINIC, VIDEO, HOME). */
    public static final String TYPE_ORDER =
            "array_position(array['CABINET','CLINIC','VIDEO','HOME']::varchar[], o.type)";

    /**
     * FR-OFF-14's live offering, for an offering {@code o} of a doctor {@code d}: active, and either at least one
     * active window, or an in-person offering of a doctor in phone-only mode (the queue-mode condition comes with ST1).
     */
    public static final String LIVE = "o.active and (exists (select 1 from practitioner.availability_window w"
            + " where w.offering_id = o.id and w.active) or (o.type in ('CABINET','CLINIC')"
            + " and d.booking_mode = 'PHONE_ONLY'))";

    private OfferingSql() {
    }
}
