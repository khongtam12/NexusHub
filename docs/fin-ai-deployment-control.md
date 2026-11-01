# Fin AI deployment control

## Boundary between deployment and rollout

`DeploymentMode` is the only runtime visibility decision:

- it answers **whether this turn may run and whether its answer is visible**;
- it is resolved per tenant and channel;
- it is re-checked before delivery for emergency shutdown.

`BotVersionConfig` no longer contains `RolloutStage`. A future progressive
release mechanism must be represented by a separate `RolloutPolicy`, for
example traffic percentage, tenant/contact allowlists, schedule, and success
criteria. That policy may select which conversations are eligible, but its
result must still resolve to one of `OFF`, `SHADOW`, or `LIVE` before the turn
starts. This prevents `LIMITED`, `EXPANDED`, and `FULL` from being treated as
aliases for `LIVE` and removes two competing sources of runtime truth.

`RuntimeDeploymentContext` captures the resolved tenant, bot version, channel,
and mode at the start of a turn. It is immutable and is passed through the
pipeline, clarification, and handoff paths.

## Runtime modes

- `OFF`: do not start the AI pipeline and do not deliver a response.
- `SHADOW`: run the pipeline, but persist the generated response as an internal message only.
- `LIVE`: allow an outbound customer response.

A tenant without a `deployment_settings` record defaults to `OFF`. A channel
override (`WEB_WIDGET`, `FACEBOOK`, `TELEGRAM`, or `EMAIL`) takes precedence
over the tenant mode.

## Safety checks

The service resolves the effective mode twice:

1. `turn_handler.handle_turn` checks before any LLM work starts.
2. `pipeline_runner.run_pipeline` and escalation delivery check immediately
   before a message is sent.

This means an Owner/Admin can use **Emergency stop** while a turn is already
being generated and the pending customer response will still be suppressed.
Clarification messages use the same rule; Shadow can never send them outbound.

## Persistence and audit

The current state is stored in MongoDB collection `deployment_settings`.
Every update also appends the old and new state, actor, reason, and timestamp to
`deployment_audit`. Updates are accepted only for `OWNER` and `ADMIN` roles.

## Service-wide emergency switch

Set this environment variable and restart `ai-service` to disable AI for every
tenant and channel:

```dotenv
FIN_AI_GLOBAL_ENABLED=false
```

Tenant settings are not deleted. The Release UI displays the global override
and prevents changes from being mistaken for an effective runtime state.

## HTTP API

- `GET /api/v1/fin-ai/deployment`: read tenant deployment state.
- `PUT /api/v1/fin-ai/deployment`: replace tenant mode and channel overrides.

The frontend calls these through the API Gateway as `/api/v1/fin-ai/deployment`.
