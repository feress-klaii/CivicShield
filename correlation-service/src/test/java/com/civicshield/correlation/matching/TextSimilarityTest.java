package com.civicshield.correlation.matching;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class TextSimilarityTest {

    @Test
    void identicalTextIsOne() {
        assertThat(TextSimilarity.jaccard("Big hole near the school", "Big hole near the school"))
                .isEqualTo(1.0);
    }

    @Test
    void unrelatedTextIsZero() {
        assertThat(TextSimilarity.jaccard("pothole near school", "street lamp broken"))
                .isEqualTo(0.0);
    }

    @Test
    void ignoresCaseAccentsAndPunctuation() {
        assertThat(TextSimilarity.jaccard("Fuite d'eau, rue Habib!", "fuite d eau rue HABIB"))
                .isEqualTo(1.0);
    }

    @Test
    void similarWordingScoresHigh() {
        assertThat(TextSimilarity.jaccard("Big hole near the school", "big hole near school!"))
                .isGreaterThan(0.7);
    }

    @Test
    void emptyOrNullIsZero() {
        assertThat(TextSimilarity.jaccard("", "anything")).isEqualTo(0.0);
        assertThat(TextSimilarity.jaccard(null, null)).isEqualTo(0.0);
    }
}