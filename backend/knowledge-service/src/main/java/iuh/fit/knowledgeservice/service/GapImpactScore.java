package iuh.fit.knowledgeservice.service;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Điểm impact 0–100 của một gợi ý gap (docs/knowledge-completion-plan.md D5).
 *
 * <p>Phần nền tăng theo log số câu hỏi, bão hoà ở {@link #SATURATION_QUESTIONS}
 * câu (1 câu ≈ 18, 5 câu ≈ 46, 20 câu ≈ 77). Dùng mốc cố định thay vì "số câu
 * nhiều nhất của tenant" để điểm của một gợi ý không đổi chỉ vì gợi ý khác tăng.
 * Sau đó nhân hệ số độ gần đây: cứ {@link #HALF_LIFE_DAYS} ngày không có câu
 * hỏi mới thì điểm giảm một nửa.</p>
 */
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
