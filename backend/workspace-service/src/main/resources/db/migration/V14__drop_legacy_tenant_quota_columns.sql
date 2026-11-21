ALTER TABLE tenant
    DROP COLUMN IF EXISTS max_agents,
    DROP COLUMN IF EXISTS max_channels,
    DROP COLUMN IF EXISTS max_kb_size_mb;

