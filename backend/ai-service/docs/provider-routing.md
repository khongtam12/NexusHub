# Configurable LLM provider routing

Every AI role resolves a complete route containing provider, model, base URL,
and API key. Provider values are defaults; role values override them.

Resolution order:

```text
ROLE_BASE_URL / ROLE_API_KEY
        ↓ when blank
PROVIDER_BASE_URL / PROVIDER_API_KEY
        ↓ when base URL is omitted
official provider endpoint
```

Provider defaults:

```env
GEMINI_BASE_URL=https://generativelanguage.googleapis.com/v1beta
OPENAI_BASE_URL=https://api.openai.com/v1
ANTHROPIC_BASE_URL=https://api.anthropic.com/v1
COHERE_BASE_URL=https://api.cohere.com/v2
```

Example: keep Gemini for generation and use an OpenAI-compatible proxy only
for the Judge:

```env
GENERATOR_PROVIDER=gemini
GENERATOR_MODEL=gemini-3.5-flash-lite

JUDGE_ENABLED=true
JUDGE_PROVIDER=openai
JUDGE_MODEL=proxy-model-id
JUDGE_BASE_URL=https://proxy.example/v1
JUDGE_API_KEY=proxy-client-key
```

Provider protocols remain native:

- `openai` calls `POST {baseUrl}/chat/completions` and `/embeddings`.
- `gemini` calls `POST {baseUrl}/models/{model}:generateContent` and
  `:embedContent`.
- `anthropic` calls `POST {baseUrl}/messages` and requests structured output
  through a forced tool call.
- `cohere` calls `POST {baseUrl}/rerank`.

An OpenAI-compatible gateway serving Gemini or Claude models must therefore use
`PROVIDER=openai`. Use `PROVIDER=anthropic` only when the gateway exposes the
native Anthropic Messages API, and `PROVIDER=gemini` only for the native Gemini
request shape.

Base URLs are validated at startup. They must use HTTP or HTTPS and cannot
contain credentials, query parameters, or fragments. Secrets are excluded from
route representations and logs.

Changing environment variables requires recreating the AI service; source-code
watch does not reload container environment variables.
