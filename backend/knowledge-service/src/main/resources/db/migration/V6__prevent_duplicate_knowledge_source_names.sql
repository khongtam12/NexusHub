ALTER TABLE knowledge_sources
    ADD COLUMN normalized_name character varying(320);

WITH ranked_sources AS (
    SELECT id,
           lower(regexp_replace(btrim(name), '[[:space:]]+', ' ', 'g')) AS canonical_name,
           row_number() OVER (
               PARTITION BY tenant_id,
                            connector_kind,
                            lower(regexp_replace(btrim(name), '[[:space:]]+', ' ', 'g'))
               ORDER BY created_at NULLS LAST, id
           ) AS duplicate_rank
    FROM knowledge_sources
)
UPDATE knowledge_sources source
SET normalized_name = CASE
    WHEN ranked.duplicate_rank = 1 THEN ranked.canonical_name
    ELSE left(ranked.canonical_name, 255) || '#legacy#' || source.id
END
FROM ranked_sources ranked
WHERE source.id = ranked.id;

ALTER TABLE knowledge_sources
    ALTER COLUMN normalized_name SET NOT NULL;

ALTER TABLE knowledge_sources
    ADD CONSTRAINT uq_ksource_tenant_kind_normalized_name
    UNIQUE (tenant_id, connector_kind, normalized_name);
