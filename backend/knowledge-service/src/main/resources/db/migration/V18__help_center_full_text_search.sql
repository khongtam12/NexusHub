-- Full-text search for the Help Center: words may appear anywhere and in any order, and results are
-- ranked with title words above body words. Postgres has no Vietnamese stemmer, so the 'simple'
-- configuration is used on accent-free text (search terms are folded the same way).

-- unaccent() is only STABLE, and a generated column needs an IMMUTABLE expression. Fixing the
-- dictionary makes the result depend on the input alone.
CREATE OR REPLACE FUNCTION kb_immutable_unaccent(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
AS $$ SELECT public.unaccent('public.unaccent'::regdictionary, $1) $$;

-- Only the start of very long bodies (extracted PDFs) is indexed: a tsvector is capped at 1 MB.
ALTER TABLE knowledge_contents ADD COLUMN IF NOT EXISTS search_vector tsvector
    GENERATED ALWAYS AS (
        setweight(to_tsvector('simple', kb_immutable_unaccent(coalesce(title, ''))), 'A') ||
        setweight(to_tsvector('simple', kb_immutable_unaccent(left(coalesce(body, ''), 100000))), 'B')
    ) STORED;

CREATE INDEX IF NOT EXISTS idx_kcontent_search_vector ON knowledge_contents USING GIN (search_vector);
