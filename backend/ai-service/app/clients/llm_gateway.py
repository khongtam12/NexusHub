"""LLM Gateway — provider abstraction for the two model roles that must stay
on different providers (design-criteria.md §6.0 decorrelation):

- generate_draft(): Google Gemini, api-contract-v0.1.md §4.4b (generator).
- verify_claim(): OpenAI gpt-5-mini, api-contract-v0.1.md §4.6 Tier B.

Decided in Milestone.md 1c — implementation (prompt, structured output
parsing) left for when this module is actually built.
"""

async def generate_draft(prompt: str) -> str:
    raise NotImplementedError


async def verify_claim(claim: str, source_text: str) -> str:
    raise NotImplementedError
