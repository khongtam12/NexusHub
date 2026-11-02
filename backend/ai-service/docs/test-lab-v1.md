# Fin AI Agent Test Lab v1

Test Lab runs a real retrieval, guardrail, generation and verification flow
for Owner/Admin/Reviewer without sending any message, process event, or
handoff to the customer channel.

## Endpoint

```text
POST /api/v1/fin-ai/test-lab/runs
```

Required gateway headers:

```text
X-Tenant-Id
X-User-Role: OWNER | ADMIN | REVIEWER
```

Example request:

```json
{
  "question": "Còn màu xanh thì sao?",
  "messages": [
    {"role": "USER", "content": "Sản phẩm ABC giá bao nhiêu?"},
    {"role": "ASSISTANT", "content": "Giá là 500.000 đồng."},
    {"role": "USER", "content": "Còn màu xanh thì sao?"}
  ],
  "prompt_version_id": "optional draft-or-published UUID",
  "policy_version_id": "optional draft-or-published UUID",
  "channel_type": "WEB_WIDGET"
}
```

`question` tương ứng với USER message cuối cùng. Client cũ chỉ gửi `question`
vẫn hoạt động; service tự chuyển nó thành một phần tử `messages[]`.

If no version ID is sent, Test Lab uses the active published Prompt and Policy.
If a version ID is sent, it must belong to the current tenant and bot; this is
how an admin tests a DRAFT before publish.

## Sandbox pipeline

```text
question → pre-guardrail → policy PRE → retrieval → mid-guardrail
         → generation with selected prompt → verify A/B → policy POST
         → answer + citations + source media
```

There is deliberately no cache, message persistence, `emit_event`, delivery,
or customer handoff call in this runner. Its output is returned only to the
admin UI.

## Response outcomes

- `ANSWER`: verified supported answer, citations, and eligible source media.
- `HANDOFF`: policy, retrieval, or verification did not permit a safe answer.
- `BLOCKED`: pre-guardrail rejected the test request.

## Phase 6B: stored evidence and Golden Questions

Each sandbox execution is now stored in MongoDB collection `test_lab_runs`
with tenant, bot, selected versions, request, result and reviewer feedback.

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/runs` | Execute and store a run. |
| `GET` | `/runs` | List tenant runs. |
| `GET` | `/runs/{runId}` | Inspect one full run. |
| `POST` | `/runs/{runId}/feedback` | Set `CORRECT`, `INCORRECT`, or `NEEDS_REVIEW`. |
| `POST` | `/runs/{runId}/golden-cases` | Create a Golden Case draft from its evidence. |
| `PATCH` | `/golden-cases/{goldenId}` | Owner/Admin classifies a Draft by category and severity. |
| `POST` | `/golden-cases/{goldenId}/approve` | Owner/Admin approves a Golden Case. |
| `POST` | `/golden-cases/runs` | Start an asynchronous Golden Suite run; returns `202` and a `PENDING` run. |
| `GET` | `/golden-cases/runs/by-id/{runId}` | Poll progress and per-case results. |
| `POST` | `/golden-cases/runs/by-id/{runId}/cancel` | Request cancellation; pending runs stop immediately and running jobs stop at the next case checkpoint. |
| `GET` | `/golden-cases/runs/latest` | Load the latest run after reopening Test Lab. |

Golden Cases are stored in `golden_cases`. A generated draft copies the full
conversation, expected outcome, stable source identity (`logical_content_id`,
`content_version_id`, `page_number`, `source_locator`) and expected media asset
IDs. Legacy document/chunk IDs are retained for backward compatibility, but
the stable source identity prevents a normal re-chunk from invalidating the suite.
Cases are classified by category and severity before approval.
Only an Owner/Admin can approve a Golden Case; a Reviewer may run tests,
provide feedback and propose a draft.

## Phase 6D-B1: asynchronous evaluation and severity-aware gate

Suite runs move through `PENDING`, `RUNNING`, then `COMPLETED` or `FAILED`.
Progress is persisted after every completed case, so the UI does not keep a long
HTTP request open. At most three cases call the AI pipeline concurrently. Network,
timeout, rate-limit and provider `5xx` failures retry up to three times with bounded
exponential backoff; deterministic failures are not retried.

For cases with expected sources, the runner reports document-level `Recall@5`,
`MRR@5`, and `nDCG@5`. Cases without an expected source, such as a pure handoff or
safety case, are excluded from the retrieval metric denominator.

The release decision applies these rules:

- every `CRITICAL` case must pass;
- at least 90% of `QUALITY` cases must pass;
- `EXPERIMENTAL` failures are visible but do not block release;
- only a completed run can satisfy the gate.

## Phase 6D-B2: durable execution and reproducible snapshots

Starting a suite stores a MongoDB job and publishes only its immutable identity to
the durable RabbitMQ queue `fin-ai.golden-suite.run`. The consumer atomically claims
the job with a worker lease before executing it. RabbitMQ acknowledges the event only
after the handler finishes; process termination therefore returns an unacknowledged
event to the queue. Expired leases, including legacy running jobs with no lease, may
be reclaimed safely. Already completed jobs are idempotent no-ops.

Every run snapshots the approved case IDs and the active Prompt, Policy, Knowledge
generation, embedding profile, generator model profile, and Core System Prompt
version. Evaluation reads those pinned versions instead of whichever versions happen
to be active later. Results are checkpointed after each case, so a reclaimed job skips
completed cases. A cancellation request is observed between case checkpoints.

Runtime controls:

- `GOLDEN_SUITE_QUEUE_NAME`: durable RabbitMQ queue name;
- `GOLDEN_SUITE_LEASE_SECONDS`: stale-worker recovery window;
- `GOLDEN_SUITE_WORKER_MAX_ATTEMPTS`: maximum worker claims before permanent failure;
- `GOLDEN_SUITE_CONCURRENCY`: bounded case-level concurrency per suite.

### Phase 6D-B2.1: orphan recovery

A periodic recovery scan detects pending jobs that were never dispatched and running
jobs whose worker lease expired. Recoverable jobs must have an immutable snapshot and
exactly `total` unique case IDs; the scanner reserves and republishes those identities
with a recovery cooldown. Legacy or corrupted jobs fail closed instead of completing
with an empty result, while stale jobs with a cancellation request become `CANCELLED`.
Duplicate queue deliveries are acknowledged when another healthy worker owns the lease.

Recovery controls:

- `GOLDEN_SUITE_RECOVERY_SCAN_SECONDS`: interval between stale-job scans;
- `GOLDEN_SUITE_PENDING_STALE_SECONDS`: grace period before a pending job is stale;
- `GOLDEN_SUITE_RECOVERY_RETRY_SECONDS`: cooldown before another republish attempt;
- `GOLDEN_SUITE_RECOVERY_BATCH_SIZE`: maximum jobs inspected per scan.

## Phase 6D-C: approved baseline and candidate regression

An Owner may explicitly promote a completed, passing run to the tenant's approved
baseline. The baseline stores the immutable case IDs, component snapshot, absolute
gate, retrieval metrics, configured tolerances, approval actor, and approval time.
It is never replaced automatically by a later run.

Each completed run is compared with that baseline on quality pass rate, Recall@K,
MRR@K, and nDCG@K. A changed case set is reported as non-comparable, critical and
absolute quality gates still apply, and any metric drop beyond its approved tolerance
blocks release readiness.

`POST /golden-cases/runs` accepts optional `prompt_version_id`,
`policy_version_id`, and `knowledge_generation_id`. Selected candidate versions are
validated for the tenant and frozen into the run snapshot before the RabbitMQ event is
published. Omitting a field preserves the previous behavior and selects the active
version. Archived Prompt/Policy and failed Knowledge generations are rejected.

The active release pre-flight also requires the latest passing run snapshot to equal
the current active Prompt, Policy, Knowledge, embedding, generator model, and Core
System Prompt versions. This prevents evidence from one candidate from unlocking
customer-visible traffic for another configuration.

Additional endpoints:

- `GET /golden-cases/baseline`: inspect the active approved baseline;
- `GET /golden-cases/baseline/history`: inspect immutable baseline replacement audit records;
- `POST /golden-cases/runs/by-id/{runId}/baseline`: Owner-only baseline approval;
- `POST /golden-cases/{goldenId}/return-to-draft`: create a new Draft revision and archive the approved source;
- `POST /golden-cases/{goldenId}/archive`: remove an obsolete approved case from future suites while preserving history.

Replacing an existing baseline requires a reason. Editing a Prompt or Policy Draft
does not overwrite its MongoDB document: the service inserts a new numbered Draft,
sets `revision_of`, and archives the previous Draft with `superseded_by`. This makes a
candidate snapshot reproducible even when another administrator continues editing.

A failed evaluation result never automatically removes its Golden Case. Owner/Admin
must either fix the product until the approved expectation passes, create a new Draft
revision when the expectation is wrong, or archive the case with an audit reason when
the business scenario is obsolete. Golden Case lifecycle changes are blocked while a
suite is `PENDING` or `RUNNING`, so an executing job cannot lose its pinned case set.

The Golden Suite UI exposes baseline audit through a lazy-loaded **View history**
drawer. It presents the initial approval or replacement event, actor, timestamp,
previous and new run, business reason, and accepted quality-drop change. Opening Test
Lab does not fetch this ledger; the request is made only when the user opens or
refreshes it.

## Phase 6D-D: deterministic policy assertions

Sandbox results persist the decisions emitted by the real Policy Engine for each
evaluated stage: action, stage, and the winning rule code. Golden Drafts may attach an
optional policy expectation containing the expected stage/action, required and
forbidden rule codes, answer permission, and handoff requirement. Legacy cases without
an expectation remain valid and skip this check.

The Golden Suite compares that expectation with persisted policy evidence; it never
infers policy compliance from answer text. Missing stages, action mismatches, missing
required rules, forbidden matches, answer-permission mismatches, and handoff mismatches
are recorded on the case evaluation. A mismatch fails the case, and a critical policy
assertion failure explicitly blocks the release gate. Policy `BLOCK` maps to a blocked
Test Lab outcome, while `FORCE_HANDOFF` maps to handoff. `REDACT` remains fail-closed to
handoff until the runtime policy engine can return transformed text.

## Phase 6D-E: advisory Independent Judge

After deterministic behavior, source, media, and policy checks, the suite may call a
separately configured Judge route. The Judge receives the approved reference answer,
candidate answer, retrieved source previews, expected outcome, and deterministic
policy evidence. Every untrusted block is delimited and explicitly treated as data to
reduce prompt-injection risk.

The persisted result includes four normalized scores (correctness, groundedness,
relevance, and policy compliance), reason, provider/model, prompt version, latency,
token usage, and whether the Judge route differs from the Generator route. Provider
errors are recorded as Judge `ERROR` and never fail the Golden Case while gate mode is
`ADVISORY`.

Owner/Admin feedback is stored in `golden_judge_reviews` and mirrored onto the suite
result for UI display. The calibration endpoint reports reviewed/agreed/disagreed and
agreement rate. Judge evidence must remain advisory until enough human-labelled cases
have been collected and an explicit enforcement threshold is approved.
