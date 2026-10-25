CREATE INDEX IF NOT EXISTS idx_ksource_tenant_last_synced
    ON knowledge_sources (tenant_id, last_synced_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_ksource_tenant_status
    ON knowledge_sources (tenant_id, sync_status);
