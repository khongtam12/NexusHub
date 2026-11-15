ALTER TABLE knowledge_sources
    ADD COLUMN source_size_bytes BIGINT NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_ksource_tenant_size
    ON knowledge_sources(tenant_id, source_size_bytes);
