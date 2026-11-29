package com.civicshield.correlation.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class DuplicateMatcherTest {

    private final DuplicateMatcher matcher = new DuplicateMatcher(100, 0.5);

    private final ReportData existing =
            new ReportData("r1", "POTHOLE", "Big hole near the school", 36.8000, 10.1800);

    @Test
    void sameSpotSameCategorySimilarTextIsDuplicate() {
        ReportData incoming =
                new ReportData("r2", "POTHOLE", "big hole near school", 36.8000, 10.1800);

        DuplicateMatcher.Match match = matcher.evaluate(incoming, existing);

        assertThat(match.duplicate()).isTrue();
        assertThat(match.reportId()).isEqualTo("r1");
        assertThat(match.reasons())
                .containsExactly("SAME_CATEGORY", "WITHIN_RADIUS", "SIMILAR_TEXT");
    }

    @Test
    void differentCategoryIsNotDuplicate() {
        ReportData incoming =
                new ReportData("r2", "BROKEN_LIGHT", "Big hole near the school", 36.8000, 10.1800);

        DuplicateMatcher.Match match = matcher.evaluate(incoming, existing);

        assertThat(match.duplicate()).isFalse();
        assertThat(match.reasons()).doesNotContain("SAME_CATEGORY");
    }

    @Test
    void threeHundredMetersAwayIsNotDuplicate() {
        ReportData incoming =
                new ReportData("r2", "POTHOLE", "Big hole near the school", 36.8027, 10.1800);

        DuplicateMatcher.Match match = matcher.evaluate(incoming, existing);

        assertThat(match.duplicate()).isFalse();
        assertThat(match.nearby()).isFalse();
        assertThat(match.distanceMeters()).isGreaterThan(250);
    }

    @Test
    void closeButUnrelatedTextIsNearbyNotDuplicate() {
        ReportData incoming =
                new ReportData("r2", "POTHOLE", "Street lamp is broken", 36.80045, 10.1800);

        DuplicateMatcher.Match match = matcher.evaluate(incoming, existing);

        assertThat(match.duplicate()).isFalse();
        assertThat(match.nearby()).isTrue();
        assertThat(match.reasons()).contains("SAME_CATEGORY", "WITHIN_RADIUS")
                .doesNotContain("SIMILAR_TEXT");
    }

    @Test
    void rejectsInvalidRules() {
        assertThatThrownBy(() -> new DuplicateMatcher(0, 0.5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DuplicateMatcher(100, 1.5))
                .isInstanceOf(IllegalArgumentException.class);
    }
}