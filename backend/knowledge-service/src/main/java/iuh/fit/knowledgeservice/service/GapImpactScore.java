package iuh.fit.knowledgeservice.service;

import java.time.Duration;
import java.time.LocalDateTime;

public final class GapImpactScore {
    static final int SATURATION_QUESTIONS = 50;
    static final double HALF_LIFE_DAYS = 30.0;

    private GapImpactScore() {
    }

    public static int base(int questionCount) {
        int n = Math.max(1, questionCount);
        double score = 100.0 * Math.log1p(n) / Math.log1p(SATURATION_QUESTIONS);
        return clamp((int) Math.round(score));
    }

    public static int current(int questionCount, LocalDateTime lastSeenAt, LocalDateTime now) {
        int base = base(questionCount);
        if (lastSeenAt == null || !now.isAfter(lastSeenAt)) {
            return base;
        }
        double days = Duration.between(lastSeenAt, now).toMinutes() / (60.0 * 24.0);
        double decayed = base * Math.pow(0.5, days / HALF_LIFE_DAYS);
        return clamp((int) Math.round(decayed));
    }

    private static int clamp(int score) {
        return Math.max(1, Math.min(100, score));
    }
}
