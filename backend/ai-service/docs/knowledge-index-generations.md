# Knowledge Index Generations

Knowledge retrieval is released as an immutable tenant snapshot instead of relying only
on mutable `is_active` flags. A generation manifest maps each logical `document_id` to
the validated `index_version` that retrieval is allowed to use.

## Publish flow

1. Ingestion writes a new inactive document version to Qdrant and OpenSearch.
2. Counts in both stores must equal the expected chunk count.
3. A `VALIDATED` generation is created by copying the current manifest and replacing the
   changed document version.
4. Physical activation flags are updated for legacy readers.
5. The Mongo active pointer is replaced for `(tenant_id, embedding_profile_id)`.
6. Retrieval reads that pointer and filters both stores by the exact manifest.

The pointer replacement is the release boundary. If physical preparation fails, the old
pointer remains active and generation-aware retrieval continues using the previous snapshot.
Every pointer change is appended to `knowledge_generation_activation_audit` with the previous
generation, target generation, actor, timestamp, and reason.

## Rollback

`POST /api/v1/fin-ai/knowledge-generations/{generationId}/activate` validates that every
document version still exists with matching non-zero counts in Qdrant and OpenSearch. It
then prepares those versions and moves the active pointer. Retired generations and their
chunks are intentionally retained, so rollback does not embed or index documents again.

## APIs

- `GET /api/v1/fin-ai/knowledge-generations`
- `GET /api/v1/fin-ai/knowledge-generations/active`
- `POST /api/v1/fin-ai/knowledge-generations/{generationId}/activate`

Activation requires `OWNER` or `ADMIN`, `X-User-Id`, and an optional audit reason.

The Fin AI Knowledge screen consumes the list endpoint as an immutable release rail. Activating
a `RETIRED` generation is presented as rollback; it changes only the active pointer and records
the actor and reason in the activation audit collection.

## Existing local indexes

When no registry pointer exists, the first publish bootstraps its base manifest by grouping
currently active OpenSearch chunks by document. Running the existing tenant resync job is
recommended after deployment so every published document receives a current version and the
first complete generation is recorded.
