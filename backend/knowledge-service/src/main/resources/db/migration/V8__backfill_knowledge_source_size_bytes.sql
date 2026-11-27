-- Backfill source_size_bytes for existing knowledge_sources rows created before V7
WITH content_bytes AS (
    SELECT
        kc.source_id,
        COALESCE(SUM(OCTET_LENGTH(COALESCE(kc.title, '')) + OCTET_LENGTH(COALESCE(kc.body, ''))), 0)::BIGINT AS text_bytes
    FROM public.knowledge_contents kc
    WHERE kc.source_id IS NOT NULL
      AND kc.status <> 'ARCHIVED'
    GROUP BY kc.source_id
),
media_bytes AS (
    SELECT
        src_assets.source_id,
        COALESCE(SUM(src_assets.byte_size), 0)::BIGINT AS asset_bytes
    FROM (
        SELECT DISTINCT kc.source_id, ma.id AS asset_id, ma.byte_size
        FROM public.knowledge_contents kc
        JOIN public.content_media cm ON cm.content_id = kc.id
        JOIN public.media_assets ma ON ma.id = cm.asset_id
        WHERE kc.source_id IS NOT NULL
    ) src_assets
    GROUP BY src_assets.source_id
),
calculated_sizes AS (
    SELECT
        ks.id AS source_id,
        GREATEST(
            COALESCE(SUBSTRING(ks.config FROM '"(?:sizeBytes|fileSize|size)"\s*:\s*([0-9]+)')::BIGINT, 0),
            COALESCE(cb.text_bytes, 0) + COALESCE(mb.asset_bytes, 0)
        ) AS resolved_bytes
    FROM public.knowledge_sources ks
    LEFT JOIN content_bytes cb ON cb.source_id = ks.id
    LEFT JOIN media_bytes mb ON mb.source_id = ks.id
    WHERE ks.source_size_bytes = 0
)
UPDATE public.knowledge_sources ks
SET source_size_bytes = cs.resolved_bytes
FROM calculated_sizes cs
WHERE ks.id = cs.source_id
  AND cs.resolved_bytes > 0;

