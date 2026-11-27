ALTER TABLE help_center_article_feedback ADD COLUMN IF NOT EXISTS reason VARCHAR(32);
ALTER TABLE help_center_article_feedback ADD COLUMN IF NOT EXISTS comment VARCHAR(500);
