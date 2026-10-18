-- Preserve the deletion semantics implemented by the application services.
-- Each block is idempotent so it is safe for local schemas that already have
-- a constraint created by a prior Hibernate ddl-auto=update run.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_kcontent_folder') THEN
        ALTER TABLE knowledge_contents
            ADD CONSTRAINT fk_kcontent_folder
            FOREIGN KEY (folder_id) REFERENCES knowledge_folders(id) ON DELETE SET NULL;
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_ksource_folder') THEN
        ALTER TABLE knowledge_sources
            ADD CONSTRAINT fk_ksource_folder
            FOREIGN KEY (folder_id) REFERENCES knowledge_folders(id) ON DELETE SET NULL;
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_kfolder_parent') THEN
        ALTER TABLE knowledge_folders
            ADD CONSTRAINT fk_kfolder_parent
            FOREIGN KEY (parent_id) REFERENCES knowledge_folders(id) ON DELETE SET NULL;
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_kcontent_version_content') THEN
        ALTER TABLE knowledge_content_versions
            ADD CONSTRAINT fk_kcontent_version_content
            FOREIGN KEY (content_id) REFERENCES knowledge_contents(id) ON DELETE CASCADE;
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_source_sync_run_source') THEN
        ALTER TABLE source_sync_runs
            ADD CONSTRAINT fk_source_sync_run_source
            FOREIGN KEY (source_id) REFERENCES knowledge_sources(id) ON DELETE CASCADE;
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_gap_suggestion_promoted_content') THEN
        ALTER TABLE content_gap_suggestions
            ADD CONSTRAINT fk_gap_suggestion_promoted_content
            FOREIGN KEY (promoted_content_id) REFERENCES knowledge_contents(id) ON DELETE SET NULL;
    END IF;
END $$;
