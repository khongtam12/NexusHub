ALTER TABLE knowledge_sources
    ADD COLUMN IF NOT EXISTS public_error_code VARCHAR(64),
    ADD COLUMN IF NOT EXISTS internal_diagnostic TEXT;

ALTER TABLE source_sync_runs
    ADD COLUMN IF NOT EXISTS public_error_code VARCHAR(64),
    ADD COLUMN IF NOT EXISTS internal_diagnostic TEXT;

COMMENT ON COLUMN knowledge_sources.last_error IS
    'User-safe sync message only. Never store exception messages or stack traces here.';
COMMENT ON COLUMN source_sync_runs.last_error IS
    'User-safe sync message only. Never store exception messages or stack traces here.';
