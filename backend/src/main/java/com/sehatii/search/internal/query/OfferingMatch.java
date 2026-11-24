package com.sehatii.search.internal.query;

import java.util.List;

/**
 * FR-SRC-02's visit-type rule for one offering, as {@link DoctorSearch}'s SQL applies it; written once more here
 * because a result card lists only the doctor's offerings that match the search (contract 1.1, ResultOffering).
 * <ul>
 *   <li>IN_PERSON (the default): a cabinet or a clinic, in the wilaya and the commune when they're given;</li>
 *   <li>VIDEO: a video offering, wherever the place;</li>
 *   <li>HOME: a home offering with a coverage area in the wilaya (which HOME requires), and, when a commune is given,
 *       an area that is the whole wilaya or that commune.</li>
 * </ul>
 */
public final class OfferingMatch {

    private OfferingMatch() {
    }

    /** A coverage area; a null commune is the whole wilaya. */
    public record Area(String wilayaCode, String communeCode) {
    }

    public static boolean matches(String visitType, String wilayaCode, String communeCode, String type,
            String offeringWilaya, String offeringCommune, List<Area> coverage) {
        switch (visitType) {
            case "VIDEO":
                return type.equals("VIDEO");
            case "HOME":
                if (!type.equals("HOME") || wilayaCode == null) {
                    return false;
                }
                for (Area area : coverage) {
                    if (area.wilayaCode().equals(wilayaCode) && (communeCode == null || area.communeCode() == null
                            || area.communeCode().equals(communeCode))) {
                        return true;
                    }
                }
                return false;
            default:
                return (type.equals("CABINET") || type.equals("CLINIC"))
                        && (wilayaCode == null || wilayaCode.equals(offeringWilaya))
                        && (communeCode == null || communeCode.equals(offeringCommune));
        }
    }
}
