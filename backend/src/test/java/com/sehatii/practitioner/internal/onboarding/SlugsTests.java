package com.sehatii.practitioner.internal.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * T-1517's rules on their own (FR-DOC-07; slice 3, D3): the names transliterated to Latin letters, the words joined
 * by hyphens, the length kept under the column's limit with room for a number, and the number on a collision. The
 * approval itself, which makes the slug once, is in {@code ApplicationApprovalApiTests}.
 */
class SlugsTests {

    @Test
    void t1517_latinNamesLoseTheirAccents_andTheWordsAreJoinedByHyphens() {
        assertThat(Slugs.base("Amîna", "Benali-Haddad")).isEqualTo("amina-benali-haddad");
        assertThat(Slugs.base("  Éloïse ", "D'Aubigné  Ç")).isEqualTo("eloise-daubigne-c");
        assertThat(Slugs.base("Jürgen", "Strauß")).isEqualTo("jurgen-strauss");
        assertThat(Slugs.base("Nour 2", "Ben.Ali")).isEqualTo("nour-2-ben-ali");
    }

    @Test
    void t1517_arabicNamesFollowTheLetterTable_andTheirMarksAreDropped() {
        assertThat(Slugs.base("كريم", "منصوري")).isEqualTo("krim-mnsouri");
        assertThat(Slugs.base("أَمِينَة", "بن علي")).isEqualTo("amina-bn-ali");
        assertThat(Slugs.base("شهرزاد", "قاسم")).isEqualTo("chhrzad-kasm");
    }

    @Test
    void t1517_aNameThatLeavesNothingIsDoctor_andALongOneIsCutAtAHyphen() {
        assertThat(Slugs.base("—", "…")).isEqualTo("doctor");
        assertThat(Slugs.base(null, "")).isEqualTo("doctor");
        String longName = Slugs.base("a".repeat(40), "b".repeat(40) + " " + "c".repeat(10));
        assertThat(longName).hasSizeLessThanOrEqualTo(Slugs.MAX_BASE).isEqualTo("a".repeat(40))
                .matches("^[a-z0-9]+(-[a-z0-9]+)*$");
        assertThat(Slugs.base("x".repeat(90), "y")).hasSize(Slugs.MAX_BASE).matches("^[a-z0-9]+$");
    }

    @Test
    void t1517_aCollisionAddsTwo_thenThree() {
        assertThat(Slugs.free("Sara", "Haddad", Set.of()::contains)).isEqualTo("sara-haddad");
        assertThat(Slugs.free("Sara", "Haddad", Set.of("sara-haddad")::contains)).isEqualTo("sara-haddad-2");
        assertThat(Slugs.free("Sara", "Haddad", Set.of("sara-haddad", "sara-haddad-2")::contains))
                .isEqualTo("sara-haddad-3");
    }
}
