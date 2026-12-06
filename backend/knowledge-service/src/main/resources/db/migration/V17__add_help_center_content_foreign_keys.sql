-- Align help_center_article_daily_views and help_center_article_feedback
-- foreign keys with KnowledgeContent (matching V3 idempotent style).

DELETE FROM help_center_article_daily_views v
WHERE NOT EXISTS (
    SELECT 1 FROM knowledge_contents c WHERE c.id = v.content_id
);

DELETE FROM help_center_article_feedback f
WHERE NOT EXISTS (
    SELECT 1 FROM knowledge_contents c WHERE c.id = f.content_id
);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_hc_daily_views_content') THEN
        ALTER TABLE help_center_article_daily_views
            ADD CONSTRAINT fk_hc_daily_views_content
            FOREIGN KEY (content_id) REFERENCES knowledge_contents(id) ON DELETE CASCADE;
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_hc_feedback_content') THEN
        ALTER TABLE help_center_article_feedback
            ADD CONSTRAINT fk_hc_feedback_content
            FOREIGN KEY (content_id) REFERENCES knowledge_contents(id) ON DELETE CASCADE;
    END IF;
END $$;

