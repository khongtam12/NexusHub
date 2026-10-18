-- The checks make this safe for an existing local schema that Hibernate
-- already updated before Flyway was introduced.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'fk_content_media_content'
          AND conrelid = 'public.content_media'::regclass
    ) THEN
        ALTER TABLE public.content_media
            ADD CONSTRAINT fk_content_media_content
            FOREIGN KEY (content_id) REFERENCES public.knowledge_contents(id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'fk_content_media_asset'
          AND conrelid = 'public.content_media'::regclass
    ) THEN
        ALTER TABLE public.content_media
            ADD CONSTRAINT fk_content_media_asset
            FOREIGN KEY (asset_id) REFERENCES public.media_assets(id);
    END IF;
END $$;
