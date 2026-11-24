package com.sehatii.practitioner.internal.query;

import com.sehatii.practitioner.PracticeQuery.CardOffering;
import java.util.List;

/**
 * Two card facts that IF-07 computes once, so search stores them and EP-101 shows the same (contract fit 1.0,
 * DoctorCard; schema choices 1.0, {@code search.doctor_entry}). Pure functions, so each rule reads in one place.
 */
final class CardRules {

    private CardRules() {
    }

    /** The location line's kind and code; a null kind when no live offering gives one. */
    record Location(String kind, String code) {
    }

    /** A price and the name of the type it belongs to (null when it's an offering's or the doctor's price). */
    record Price(Integer amount, String forType) {
    }

    /** A live offering's effective price before types (FR-SVC-08: the override, else the doctor's default). */
    record OfferingPrice(long offeringId, Integer price) {
    }

    /** An active consultation type's name and own price. */
    record TypePrice(String name, Integer price) {
    }

    static final Price NO_PRICE = new Price(null, null);

    /**
     * FR-DOC-09, as contract fit 1.0 writes it for DoctorCard: the commune of the first live in-person offering, else
     * VIDEO when a live video offering exists, else the wilaya of the home coverage (its first area, by wilaya then
     * commune). The offerings come in type order (CABINET, CLINIC, VIDEO, HOME), then id, so "first" is that order. A
     * home offering without a coverage area gives no place; with nothing else live the kind is null.
     */
    static Location location(List<CardOffering> live) {
        for (CardOffering o : live) {
            if (o.type().equals("CABINET") || o.type().equals("CLINIC")) {
                return new Location("COMMUNE", o.communeCode());
            }
        }
        for (CardOffering o : live) {
            if (o.type().equals("VIDEO")) {
                return new Location("VIDEO", null);
            }
        }
        for (CardOffering o : live) {
            if (o.type().equals("HOME") && !o.coverage().isEmpty()) {
                return new Location("HOME_AREA", o.coverage().getFirst().wilayaCode());
            }
        }
        return new Location(null, null);
    }

    /**
     * The lowest published effective price (BR-26, FR-SVC-08): nothing unless the doctor's prices are SHOWN, which
     * no v1 doctor's are (CN-7: a known limitation). Otherwise, per live offering: with no types, the offering's
     * price; with types, each type's own price when set, else the offering's. The lowest wins, the first in order on
     * a tie (offerings in type order, types by duration then name); {@code forType} names the type when the winner is
     * a type's own price.
     */
    static Price lowestPrice(String priceVisibility, List<OfferingPrice> offerings, List<TypePrice> types) {
        if (!"SHOWN".equals(priceVisibility)) {
            return NO_PRICE;
        }
        Price best = NO_PRICE;
        for (OfferingPrice o : offerings) {
            if (types.isEmpty()) {
                best = lower(best, new Price(o.price(), null));
                continue;
            }
            for (TypePrice t : types) {
                best = lower(best, t.price() != null ? new Price(t.price(), t.name()) : new Price(o.price(), null));
            }
        }
        return best;
    }

    private static Price lower(Price best, Price candidate) {
        if (candidate.amount() == null) {
            return best;
        }
        return best.amount() == null || candidate.amount() < best.amount() ? candidate : best;
    }
}
