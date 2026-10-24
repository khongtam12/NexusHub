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
