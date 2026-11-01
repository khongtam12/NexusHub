# AI service structure

The service keeps its existing public contracts while separating composition,
HTTP transport, use cases, business pipeline, integrations, and workers.

## Packages

- `app.main`: composition root. It creates FastAPI, attaches routers and the
  lifecycle only; it contains no endpoint or business logic.
- `app.api`: HTTP transport. `routers` own the unchanged public paths and
  request/response handling; `dependencies` validates transport concerns such
  as `X-Tenant-Id`.
- `app.bootstrap`: process lifecycle. It starts/stops workers and closes
  external clients exactly as the former `main.py` did.
- `app.application`: use-case orchestration. `conversations.turn_handler` is
  the inbound facade, `pipeline_runner` coordinates a turn,
  `info_task_processor` executes one INFO task, and `escalation_service`
  handles clarification/handoff. `application.pipeline` contains the stages
  that coordinate I/O: retrieval, routing, generation and verification.
  `application.ports` declares the LLM and search capabilities those stages
  need. `knowledge.indexer` owns embedding and index writes; `knowledge_sync`,
  seed and Copilot reuse it.
- `app.domain`: business entities, value objects and pure decision logic.
  The bounded contexts are `conversation`, `knowledge`, `evaluation`, and
  `observability`. `domain.pipeline` contains pure policy, guardrail,
  escalation and assembly rules plus their typed contracts. It never imports
  HTTP, databases, search engines or LLM gateways.
- `app.infrastructure`: concrete integrations only: HTTP platform/knowledge
  gateways, LLM, Qdrant, OpenSearch, Mongo persistence, and tracing. LLM
  routing is split between `llm.routing` (configuration), `llm.registry`
  (provider capabilities), `llm.gateway` (retry/fallback/telemetry), and the
  provider adapters.
- `app.infrastructure.adapters`: implements application ports with the LLM
  gateway, Qdrant and OpenSearch. The composition root binds these adapters at
  startup, so application stages do not know concrete SDKs or clients.
- `app.workers`: Redis turn debounce/consumer and RabbitMQ knowledge-sync
  consumer. Their topic, queue and payload contracts are unchanged.

The former `app.schemas` compatibility package has been removed. HTTP models
live in `app.api.contracts`; pipeline inputs and outputs live in
`app.domain.pipeline.contracts`.

## Customer message flow

1. Message service publishes the existing customer-message event to Redis.
2. `workers.redis_turn_worker` ignores non-customer events, debounces events
   for the same conversation, then emits one `CoalescedTurn`.
3. `bootstrap.lifespan` forwards that turn to
   `application.conversations.turn_handler.handle_turn`.
4. The turn handler validates conversation/contact/tenant and calls
   `pipeline_runner`.
5. The runner executes guardrail/router/coverage, delegates each INFO task to
   `info_task_processor`, then assembles the result or calls
   `escalation_service`.
6. The processor runs retrieval, policy, generation and verification, records
   citations/traces, and returns a task outcome to the runner.
7. The resulting outbound message and process events retain the same payloads
   and destinations as before the refactor.

## LLM role routing

Every role has an independently configurable provider and model:

- `GENERATOR_PROVIDER` / `GENERATOR_MODEL`
- `ROUTER_PROVIDER` / `ROUTER_MODEL`
- `VERIFIER_PROVIDER` / `VERIFIER_MODEL`
- `EMBEDDING_PROVIDER` / `EMBEDDING_MODEL`
- `RERANKER_PROVIDER` / `RERANKER_MODEL`

Generator, router, and verifier may also define one explicit fallback route.
Changing a model never changes the provider endpoint implicitly. The registry
rejects unsupported combinations, such as asking Gemini to rerank, before a
customer turn is consumed. Configured routes must have their provider API key.

Timeouts, HTTP 429, and HTTP 5xx responses are retried and may move to the
configured fallback. HTTP 400/401/403 responses stop immediately because they
indicate a bad request, invalid credentials, or missing permission. Each call
logs role, provider, model, attempt, status, and latency without logging keys.

## Embedding profile and vector isolation

An embedding profile binds all values that define a vector space:

- `EMBEDDING_PROFILE_ID`
- `EMBEDDING_PROVIDER`
- `EMBEDDING_MODEL`
- `EMBEDDING_DIMENSION`
- `KNOWLEDGE_VECTOR_COLLECTION`

Indexed Qdrant payloads contain `embedding_profile_id`, and retrieval filters
by the active profile. Qdrant collection dimensions are checked before use and
an embedding response with an unexpected dimension is rejected. OpenSearch
uses the independent `KNOWLEDGE_SEARCH_INDEX` because lexical tokens do not
depend on an embedding model.

Changing only router, generator, verifier, or reranker does not require a
knowledge reindex. Changing the embedding provider, model, dimension, text
normalization, or chunking requires a new profile and a full re-embedding from
the source chunks.

Recommended migration sequence:

1. Define a new profile ID and versioned Qdrant collection name.
2. Keep the current profile serving traffic.
3. Re-embed all published knowledge into the new collection.
4. Run retrieval regression tests and compare document/chunk counts.
5. Deploy the new profile configuration and restart the AI service.
6. Keep the old collection for rollback, then remove it after the observation
   period.

The service never converts old vectors. It always regenerates them from the
original chunk text.

## Compatibility guarantees

- No HTTP method or path changed.
- No Redis topic, debounce rule, RabbitMQ queue, DTO/payload, or external
  service URL changed. New optional environment variables configure LLM
  routing and embedding isolation.
- The FastAPI entrypoint remains `app.main:app`.
- A route-contract unit test protects the existing HTTP surface.
