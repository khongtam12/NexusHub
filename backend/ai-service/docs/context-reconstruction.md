# Context Reconstruction API

`GET /api/v1/fin-ai/traces/{traceId}/context` lets an authenticated tenant Owner or Admin inspect
the exact context associated with a generation span without storing the complete prompt in MongoDB.

At generation time the trace stores:

- the redacted customer query and redacted recent messages;
- safe chunk IDs, policy summary and original context budget;
- Prompt, Policy, Knowledge Generation and model profile versions;
- the final prompt hash.

On request, the use case tenant-scopes the trace, loads immutable Prompt/Policy versions, resolves
the recorded Knowledge Generation and fetches only chunk IDs belonging to that generation manifest.
It then runs the same Context Compiler and compares the reconstructed hash with the recorded hash.

- `EXACT`: all components were resolved and the hashes match.
- `PARTIAL`: an old trace lacks snapshots, a component/chunk is unavailable, or the hashes differ.

The API never silently substitutes the current active Knowledge Generation for the recorded one.
This prevents a debugging request from presenting today's knowledge as the context used by an older
answer.
