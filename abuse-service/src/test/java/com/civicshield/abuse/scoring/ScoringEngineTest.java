package com.civicshield.abuse.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ScoringEngineTest {

    private static final String GOOD_TEXT =
            "There is a large pothole on Avenue Habib Bourguiba near the school.";

    private static class FakeActivity implements ActivityLookup {
        final int sameText;
        final int recent;

        FakeActivity(int sameText, int recent) {
            this.sameText = sameText;
            this.recent = recent;
        }

        @Override
        public int sameTextCount(String userId, String textHash) {
            return sameText;
        }

        @Override
        public int recentReportCount(String userId) {
            return recent;
        }
    }

    private ScoringEngine engine(ActivityLookup activity) {
        return new ScoringEngine(ScoringConfig.defaults(), activity);
    }

    @Test
    void cleanReportScoresZero() {
        ScoreResult r = engine(ActivityLookup.NONE).score("u1", GOOD_TEXT);
        assertEquals(0, r.score());
        assertEquals(RiskBand.NONE, r.band());
        assertTrue(r.reasons().isEmpty());
        assertFalse(r.flagged());
        assertFalse(r.manualReviewRecommended());
    }

    @Test
    void shortTextIsPenalised() {
        ScoreResult r = engine(ActivityLookup.NONE).score("u1", "help");
        assertEquals(20, r.score());
        assertEquals(RiskBand.LOW, r.band());
        assertEquals(List.of("TOO_SHORT_OR_EMPTY"), r.reasons());
    }

    @Test
    void nullTextIsTreatedAsEmpty() {
        ScoreResult r = engine(ActivityLookup.NONE).score("u1", null);
        assertEquals(List.of("TOO_SHORT_OR_EMPTY"), r.reasons());
    }

    @Test
    void keywordIsCountedOnceEvenWithSeveralMatches() {
        ScoreResult r = engine(ActivityLookup.NONE)
                .score("u1", "Click here to win FREE MONEY now, this text is long enough");
        assertEquals(40, r.score());
        assertEquals(RiskBand.MEDIUM, r.band());
        assertEquals(List.of("KEYWORD"), r.reasons());
        assertTrue(r.flagged());
        assertTrue(r.manualReviewRecommended());
    }

    @Test
    void keywordMatchesWholeWordsOnly() {
        ScoringConfig config = new ScoringConfig(java.util.Set.of("ass"), 10, 20, 40, 50, 30, 5);
        ScoreResult r = new ScoringEngine(config, ActivityLookup.NONE)
                .score("u1", "The classic street sign is damaged near the pass");
        assertTrue(r.reasons().isEmpty());
    }

    @Test
    void repeatedTextAddsWeight() {
        ScoreResult r = engine(new FakeActivity(1, 0)).score("u1", GOOD_TEXT);
        assertEquals(50, r.score());
        assertEquals(List.of("REPEATED_TEXT"), r.reasons());
        assertEquals(RiskBand.MEDIUM, r.band());
    }

    @Test
    void rateRuleTriggersAtTheLimit() {
        assertEquals(List.of("RATE"), engine(new FakeActivity(0, 5)).score("u1", GOOD_TEXT).reasons());
        assertTrue(engine(new FakeActivity(0, 4)).score("u1", GOOD_TEXT).reasons().isEmpty());
    }

    @Test
    void historyRulesAreSkippedWithoutUser() {
        ActivityLookup mustNotBeCalled = new ActivityLookup() {
            @Override
            public int sameTextCount(String userId, String textHash) {
                throw new AssertionError("must not be called");
            }

            @Override
            public int recentReportCount(String userId) {
                throw new AssertionError("must not be called");
            }
        };
        ScoreResult r = engine(mustNotBeCalled).score("", GOOD_TEXT);
        assertEquals(0, r.score());
    }

    @Test
    void scoreIsCappedAtOneHundred() {
        ScoreResult r = engine(new FakeActivity(3, 9)).score("u1", "stupid");
        assertEquals(100, r.score());
        assertEquals(RiskBand.HIGH, r.band());
        assertEquals(4, r.reasons().size());
    }

    @Test
    void riskBandBoundaries() {
        assertEquals(RiskBand.NONE, RiskBand.fromScore(9));
        assertEquals(RiskBand.LOW, RiskBand.fromScore(10));
        assertEquals(RiskBand.LOW, RiskBand.fromScore(39));
        assertEquals(RiskBand.MEDIUM, RiskBand.fromScore(40));
        assertEquals(RiskBand.MEDIUM, RiskBand.fromScore(69));
        assertEquals(RiskBand.HIGH, RiskBand.fromScore(70));
    }

    @Test
    void sameTextWithDifferentSpacingHasTheSameHash() {
        assertEquals(ScoringEngine.textHash("Pothole  on   main road"),
                ScoringEngine.textHash("  pothole on main road "));
    }
}