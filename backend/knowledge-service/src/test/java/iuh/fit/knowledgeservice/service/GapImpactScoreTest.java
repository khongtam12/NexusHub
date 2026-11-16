package iuh.fit.knowledgeservice.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GapImpactScoreTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 16, 12, 0);

    @Test
    void baseGrowsWithQuestionCountAndSaturatesAt100() {
        assertEquals(18, GapImpactScore.base(1));
        assertEquals(46, GapImpactScore.base(5));
        assertEquals(77, GapImpactScore.base(20));
        assertEquals(100, GapImpactScore.base(50));
        assertEquals(100, GapImpactScore.base(500));
        assertEquals(GapImpactScore.base(1), GapImpactScore.base(0));
    }

    @Test
    void scoreHalvesAfterOneHalfLifeWithoutNewQuestions() {
        int fresh = GapImpactScore.current(20, NOW, NOW);
        int aged = GapImpactScore.current(20, NOW.minusDays(30), NOW);

        assertEquals(GapImpactScore.base(20), fresh);
        assertEquals(Math.round(fresh / 2.0), aged);
    }

    @Test
    void scoreNeverDropsBelowOne() {
        assertTrue(GapImpactScore.current(1, NOW.minusYears(5), NOW) >= 1);
    }
}
