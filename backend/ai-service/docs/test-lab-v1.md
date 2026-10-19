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
  "question": "Giá gói Pro là bao nhiêu?",
  "prompt_version_id": "optional draft-or-published UUID",
  "policy_version_id": "optional draft-or-published UUID",
  "channel": "WEB"
}
```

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
| `POST` | `/golden-cases/{goldenId}/approve` | Owner/Admin approves a Golden Case. |

Golden Cases are stored in `golden_cases`. A generated draft copies the tested
question, expected outcome, cited document IDs and cited chunk IDs. This makes
the regression expectation traceable back to the human-reviewed test run.
Only an Owner/Admin can approve a Golden Case; a Reviewer may run tests,
provide feedback and propose a draft.
