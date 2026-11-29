package com.civicshield.correlation.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

class GeoDistanceTest {

    @Test
    void samePointIsZero() {
        assertThat(GeoDistance.haversineMeters(36.8, 10.18, 36.8, 10.18)).isEqualTo(0.0);
    }

    @Test
    void oneThousandthOfADegreeOfLatitudeIsAbout111Meters() {
        assertThat(GeoDistance.haversineMeters(36.8000, 10.18, 36.8010, 10.18))
                .isCloseTo(111.2, within(0.5));
    }

    @Test
    void longitudeDegreesGetShorterAwayFromTheEquator() {
        assertThat(GeoDistance.haversineMeters(36.8, 10.180, 36.8, 10.181))
                .isCloseTo(89.0, within(1.0));
    }
}