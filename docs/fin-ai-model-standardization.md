# Fin AI model standardization

## Canonical types

- `ChannelType` is the customer communication channel: `WEB_WIDGET`,
  `TELEGRAM`, `FB_MESSENGER`, or `EMAIL`. Legacy boundary values such as
  `WEB` and `FACEBOOK` are normalized before entering the domain.
- `KnowledgeAudience` is deliberately separate. It selects the indexed
  enablement flag (`fin_enabled` or `copilot_enabled`) and is not a customer
  channel.
- `CoverageStatus`, `PolicyStage`, and `PolicyRuleAction` are enums rather
  than free-form strings.
- Tenant policy versions contain typed `PolicyRule` values end to end.
- `Turn.uncovered_spans` contains `UncoveredSpan` objects instead of arbitrary
  dictionaries.

All Pydantic collection defaults use `Field(default_factory=...)` so model
instances never communicate ownership of mutable state ambiguously.

## Multi-turn persistence

MongoDB collection `ai_turns` records the input, effective deployment mode,
channel, coverage, sentiment, urgency, delivery ID, and terminal state for
each AI turn.

MongoDB collection `ai_tasks` records routed tasks and their lifecycle. Tasks
that reach `NEEDS_INFO`, `NEEDS_CONFIRM`, or another non-terminal state are
loaded into `RouterInput.open_tasks` on the next turn. If the router returns
the existing task ID, the same task is resumed and `last_touched_turn_id` is
advanced instead of creating a duplicate task.

Terminal task states are `DONE`, `FAILED`, `CANCELLED`, and `ESCALATED`.

## Tenant bot-version registry

MongoDB collection `bot_versions` owns bot-version identity. The initial ID is
deterministically derived from the tenant and version number, so it remains
stable across restarts while never being shared by unrelated tenants.

`BotVersionConfig` is still the runtime aggregate: it combines the registry
identity, runtime limits, and the currently published prompt and policy. It is
not itself a second persisted bot-version document.

## Model and contract boundaries

The Python service uses explicit boundaries comparable to Entity/DTO/Request/
Response packages in Java, without treating every Pydantic model as an HTTP
DTO:

- `app.domain.<context>` owns business entities, value objects, and enums.
- `app.domain.pipeline.contracts` owns typed inputs and outputs exchanged by
  pipeline stages. It replaces the former catch-all `app.schemas.pipeline`.
- `app.api.contracts` owns HTTP request and response models only. Routers do
  not declare Pydantic models and always declare a `response_model` for data
  endpoints.
- `app.infrastructure.persistence.documents` owns the MongoDB representation.
- `app.infrastructure.persistence.mappers` converts Mongo documents to and
  from domain models.
- `app.infrastructure.persistence.patches` provides validated, field-limited
  updates instead of accepting arbitrary `**changes`.

The old `app.schemas` re-export shims have been removed after all consumers
were migrated to their owning packages. Architecture tests prevent the domain
from importing API, application, infrastructure, or legacy schema modules.
They also prevent executable application pipeline stages from bypassing ports
to call infrastructure directly.

## Clean Architecture dependency direction

The executable pipeline is split by responsibility:

- Pure decisions (`policy`, guardrails, escalation and assembly) remain in
  `app.domain.pipeline`.
- I/O-coordinating stages (`retrieval`, routing, generation and verification)
  live in `app.application.pipeline`.
- `app.application.ports.pipeline` describes the LLM, vector-search and
  lexical-search capabilities required by those stages.
- `app.infrastructure.adapters.pipeline` implements those ports using the
  existing LLM gateway, Qdrant and OpenSearch clients.
- `app.bootstrap.lifespan` is the composition root that binds concrete
  adapters. Evaluation scripts bind the same adapters explicitly because they
  execute without the FastAPI lifecycle.

For the executable AI answer pipeline, the dependency direction is now
`domain <- application <- infrastructure/bootstrap`; its business rules and
use-case stages no longer import vendor clients. Other application areas can
be migrated behind dedicated ports incrementally without changing this
boundary.

## Channel-specific deployment

Channel Service remains the source of truth for channel instances. AI Service
stores only deployment policy at three levels: tenant default,
`channel_type_modes`, and `channel_modes` keyed by channel ID. Runtime
resolution applies the global kill switch first, then the channel-ID override,
the channel-type override, and finally the tenant default.

The Release UI loads the tenant channel directory and deployment settings in
parallel, then computes each channel's effective mode without copying channel
names, credentials, or connection configuration into AI Service. Writes that
contain channel-ID overrides are validated against Channel Service before
MongoDB is updated. Legacy documents whose `channel_modes` keys were channel
types are converted to `channel_type_modes` when read.

Naming convention:

| Responsibility | Example |
| --- | --- |
| Domain entity/value | `Turn`, `Task`, `UncoveredSpan` |
| Pipeline contract | `RetrievalInput`, `RetrievalOutput` |
| HTTP input | `CreatePolicyVersionRequest` |
| HTTP output | `PolicyVersionResponse` |
| Mongo representation | `TurnDocument`, `TaskDocument` |
| Validated persistence update | `TurnPatch`, `TaskPatch` |
