ALTER TABLE content_gap_suggestions ADD COLUMN IF NOT EXISTS asked_since_dismissed INTEGER NOT NULL DEFAULT 0;
