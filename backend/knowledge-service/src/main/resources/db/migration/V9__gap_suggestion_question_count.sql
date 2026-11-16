-- docs/knowledge-completion-plan.md GĐ3: impact tính từ số câu hỏi + độ gần đây,
-- gộp câu hỏi mới vào gợi ý NEW sẵn có, lưu hội thoại gốc.
ALTER TABLE content_gap_suggestions
    ADD COLUMN question_count INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN last_seen_at TIMESTAMP(6) WITHOUT TIME ZONE,
    ADD COLUMN conversation_ids TEXT NOT NULL DEFAULT '[]';

-- Trước GĐ3, impact_score chính là số câu hỏi trong nhóm.
UPDATE content_gap_suggestions
SET question_count = GREATEST(impact_score, 1),
    last_seen_at = detected_at;
