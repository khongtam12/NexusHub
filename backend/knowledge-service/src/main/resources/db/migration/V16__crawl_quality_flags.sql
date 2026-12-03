ALTER TABLE knowledge_contents
    ADD COLUMN IF NOT EXISTS quality_flag VARCHAR(32);

ALTER TABLE source_sync_runs
    ADD COLUMN IF NOT EXISTS pages_flagged INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS skip_reasons TEXT;

COMMENT ON COLUMN knowledge_contents.quality_flag IS
    'Why a crawled page looks low quality (e.g. THIN_CONTENT). NULL means no quality concern.';
COMMENT ON COLUMN source_sync_runs.skip_reasons IS
    'JSON object counting skipped pages by reason, e.g. {"LOGIN_REQUIRED":8,"THIN_CONTENT":2}.';
