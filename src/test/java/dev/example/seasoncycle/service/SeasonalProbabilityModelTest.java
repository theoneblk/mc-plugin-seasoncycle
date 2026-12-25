package dev.example.seasoncycle.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SeasonalProbabilityModelTest {

    @Test
    void zeroNeverHappensAndOneAlwaysHappensOnce() {
        assertEquals(0, SeasonalProbabilityModel.occurrences(0.0, 0.0));
        assertEquals(1, SeasonalProbabilityModel.occurrences(1.0, 0.0));
        assertEquals(1, SeasonalProbabilityModel.occurrences(1.0, 0.999));
    }

    @Test
    void fractionsAreChances() {
        assertEquals(1, SeasonalProbabilityModel.occurrences(0.8, 0.79));
        assertEquals(0, SeasonalProbabilityModel.occurrences(0.8, 0.81));
        assertEquals(2, SeasonalProbabilityModel.occurrences(1.25, 0.2));
        assertEquals(1, SeasonalProbabilityModel.occurrences(1.25, 0.3));
    }
}
