ALTER TABLE content_gap_suggestions
    ADD COLUMN IF NOT EXISTS question_count INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMP(6) WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS conversation_ids TEXT NOT NULL DEFAULT '[]';

UPDATE content_gap_suggestions
SET question_count = GREATEST(impact_score, 1),
    last_seen_at = detected_at
WHERE last_seen_at IS NULL;
