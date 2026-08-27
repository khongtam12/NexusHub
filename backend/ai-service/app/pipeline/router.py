"""api-contract-v0.1.md §4.2 — Router (+ Coverage Check).

route() and check_coverage() are two separate model calls, decorrelated
(§5.4): coverage check only sees redacted_text + tasks, never the router's
reasoning that produced them.

route() returns RouteResult ({tasks, signals}), not the full RouterOutput —
coverage is deliberately produced elsewhere so it stays decorrelated.
Combining route() + check_coverage() into RouterOutput is the Orchestrator's
job (Phase 4), not this module's.

Confidence (§5.7 — never self-reported by the model): the model's raw
output has no confidence field at all; route() computes it afterward from
two external signals — required-slot completeness against
`tool_param_schemas`, and embedding similarity between `redacted_text` and
the nearest `router_examples` example for the matched tool_code. track=info
tasks get a fixed neutral score — info has no tool/slot to be confident
about (§5.2), the real gate for info answers is Retrieval + Verification
downstream, not Router.

Taxonomy closure (§5.1/§5.2): the JSON schema's `task` enum is built from
the tool_codes actually present in `router_examples`, plus "unknown" (the
model's only way to say "this looks like read/action but doesn't match any
tool I know") and "NONE" (used for track=info, which has no tool). The
model physically cannot emit a tool_code outside this set — closed by
construction, not validated after the fact.

Model/provider: whichever `llm_gateway.ROLE_CONFIG[Role.ROUTER]` names
(currently OpenAI `gpt-5-mini`, Milestone.md 1g) — this module only calls
`llm_gateway.route_call()` and writes schemas in the standard (lowercase)
JSON Schema dialect; it never hardcodes a provider or model.
"""

from __future__ import annotations

import json
import math

from app.clients import llm_gateway
from app.clients.llm_gateway import EmbeddingTaskType
from app.schemas.entities import Track
from app.schemas.pipeline_io import (
    Coverage,
    RouteResult,
    RouterExample,
    RouterInput,
    RoutedTask,
    Signals,
)

_INFO_CONFIDENCE = 0.85  # see module docstring — no slot/example signal exists for info track


def _group_examples_by_tool(examples: list[RouterExample]) -> dict[str, list[str]]:
    grouped: dict[str, list[str]] = {}
    for e in examples:
        grouped.setdefault(e.tool_code, []).append(e.sample_text)
    return grouped


def _build_route_schema(tool_codes: list[str]) -> dict:
    # Standard JSON Schema (lowercase types, additionalProperties false +
    # every property in `required` at every object level) — llm_gateway.py
    # converts to whatever dialect the actual configured provider needs
    # (app/clients/llm_gateway.py::_to_gemini_schema).
    task_enum = [*tool_codes, "unknown", "NONE"]
    return {
        "type": "object",
        "properties": {
            "tasks": {
                "type": "array",
                "items": {
                    "type": "object",
                    "properties": {
                        "id": {"type": "string"},
                        "track": {"type": "string", "enum": ["info", "read", "action"]},
                        "task": {"type": "string", "enum": task_enum},
                        "query": {"type": "string"},
                        "params": {
                            "type": "array",
                            "items": {
                                "type": "object",
                                "properties": {
                                    "key": {"type": "string"},
                                    "value": {"type": "string"},
                                },
                                "required": ["key", "value"],
                                "additionalProperties": False,
                            },
                        },
                        "depends_on": {"type": "array", "items": {"type": "string"}},
                    },
                    "required": ["id", "track", "task", "query", "params", "depends_on"],
                    "additionalProperties": False,
                },
            },
            "signals": {
                "type": "object",
                "properties": {
                    "sentiment": {"type": "number"},
                    "urgency": {"type": "string", "enum": ["LOW", "MEDIUM", "HIGH"]},
                },
                "required": ["sentiment", "urgency"],
                "additionalProperties": False,
            },
        },
        "required": ["tasks", "signals"],
        "additionalProperties": False,
    }


def _build_route_prompt(data: RouterInput, grouped_examples: dict[str, list[str]]) -> str:
    # Field names must be spelled out here — found by testing (2026-08-18):
    # telling the model only "trích đúng tên field tool cần" without ever
    # stating what that name IS let it invent a plausible-but-wrong key
    # ("new_email" instead of the schema's "email"). Naming it explicitly
    # makes the correct key the only option, not a hopeful inference.
    tools_block_lines = []
    for code, examples in grouped_examples.items():
        param_names = list(data.tool_param_schemas.get(code, {}).get("properties", {}))
        suffix = f" (tham số cần trích, đúng tên: {', '.join(param_names)})" if param_names else ""
        tools_block_lines.append(f"- {code}{suffix}: " + " | ".join(examples))
    tools_block = "\n".join(tools_block_lines) or "(không có tool nào)"
    open_tasks_block = (
        "\n".join(f"- task {t.id} đang ở trạng thái {t.status}" for t in data.open_tasks)
        or "(không có)"
    )
    return (
        "Phân rã tin nhắn khách hàng thành các task.\n"
        '- track=info: câu hỏi thông tin chung (giá gói, so sánh gói, hướng dẫn, chính sách) '
        '— KHÔNG liên quan dữ liệu cá nhân của khách. task="NONE", '
        '"query" là tóm tắt ngắn chủ đề câu hỏi (vd "so sánh gói Pro và Team").\n'
        "- track=read: tra cứu DỮ LIỆU CÁ NHÂN của chính khách. Bắt buộc map đúng 1 tool "
        'trong danh sách dưới, hoặc "unknown" nếu không khớp tool nào.\n'
        "- track=action: yêu cầu thay đổi dữ liệu cá nhân của khách. Bắt buộc map đúng 1 "
        'tool, hoặc "unknown".\n'
        'Phân biệt rõ: câu hỏi SO SÁNH/CHUNG (vd "gói Pro với Team khác gì") là info; câu hỏi '
        'TRA CỨU CỦA CHÍNH KHÁCH (vd "tôi đang dùng gói gì") là read.\n\n'
        f"Danh sách tool (track read/action):\n{tools_block}\n\n"
        f"Task đang mở từ trước:\n{open_tasks_block}\n\n"
        'Với track=read/action, trích tham số vào "params" dạng [{"key":..., "value":...}] '
        "theo đúng tên field tool cần.\n\n"
        f'Tin nhắn khách hàng: "{data.redacted_text}"'
    )


def _cosine(a: list[float], b: list[float]) -> float:
    dot = sum(x * y for x, y in zip(a, b, strict=True))
    norm_a = math.sqrt(sum(x * x for x in a))
    norm_b = math.sqrt(sum(y * y for y in b))
    return dot / (norm_a * norm_b) if norm_a and norm_b else 0.0


def _slot_completeness(params: dict, schema: dict) -> float:
    required = schema.get("required", [])
    if not required:
        return 1.0
    filled = sum(1 for field in required if params.get(field))
    return filled / len(required)


async def _example_similarity(text_vec: list[float], examples: list[str]) -> float:
    if not examples:
        return 0.0
    scores = []
    for example in examples:
        example_vec = await llm_gateway.embed_text(example, EmbeddingTaskType.DOCUMENT)
        scores.append(_cosine(text_vec, example_vec))
    return max(scores)


async def route(data: RouterInput) -> RouteResult:
    grouped_examples = _group_examples_by_tool(data.router_examples)
    schema = _build_route_schema(sorted(grouped_examples))
    prompt = _build_route_prompt(data, grouped_examples)

    raw = await llm_gateway.route_call(prompt, schema)
    parsed = json.loads(raw)

    text_vec: list[float] | None = None
    tasks: list[RoutedTask] = []
    for t in parsed["tasks"]:
        # Prompt/schema ask for lowercase "info|read|action" (matches the
        # canonical example JSON in design-criteria.md §5), but the Track
        # enum's own values are uppercase — found by testing, not visible
        # from reading either file alone.
        track = Track(t["track"].upper())
        params = {p["key"]: p["value"] for p in t.get("params") or []}

        query = None
        if track is Track.INFO:
            task_code = None
            query = t.get("query") or None
            confidence = _INFO_CONFIDENCE
        else:
            task_code = t["task"]
            if text_vec is None:
                text_vec = await llm_gateway.embed_text(
                    data.redacted_text, EmbeddingTaskType.QUERY
                )
            slot_score = _slot_completeness(params, data.tool_param_schemas.get(task_code, {}))
            sim_score = await _example_similarity(
                text_vec, grouped_examples.get(task_code, [])
            )
            confidence = (slot_score + sim_score) / 2

        tasks.append(
            RoutedTask(
                id=t["id"],
                task=task_code,
                query=query,
                track=track,
                params=params or None,
                depends_on=t.get("depends_on") or [],
                confidence=confidence,
            )
        )

    signals = Signals(**parsed["signals"])
    return RouteResult(tasks=tasks, signals=signals)


_COVERAGE_SCHEMA = {
    "type": "object",
    "properties": {"uncovered_spans": {"type": "array", "items": {"type": "string"}}},
    "required": ["uncovered_spans"],
    "additionalProperties": False,
}


async def check_coverage(redacted_text: str, tasks: list[RoutedTask]) -> Coverage:
    # Decorrelated (§5.4): only task labels, never why the router picked
    # them. `query` is what makes an info task's label meaningful — without
    # it the checker sees a bare track name ("INFO") with no topic and
    # (found by testing) flags the whole message as uncovered even when
    # routing was correct.
    task_labels = (
        "\n".join(f"- {t.task or t.query or t.track.value}" for t in tasks)
        or "(không có task nào)"
    )
    prompt = (
        "Tin nhắn gốc của khách hàng:\n"
        f"{redacted_text}\n\n"
        "Danh sách việc đã được xử lý (không biết lý do tại sao):\n"
        f"{task_labels}\n\n"
        "Nhiệm vụ: tìm phần ý định/thông tin nào của TIN NHẮN GỐC chưa được việc nào ở trên phụ trách. "
        "Trả về danh sách đoạn văn bản trích nguyên văn từ tin nhắn gốc còn bị bỏ sót. "
        "Lưu ý quan trọng: Bỏ qua hoàn toàn các từ chào hỏi, từ đệm giao tiếp, từ thừa (ví dụ: 'chào shop', 'cho mình hỏi', 'hãy cho tôi hỏi về', 'của shop với ạ', 'nhé shop', 'ạ', 'với'... ). Chỉ trích xuất những cụm từ thực sự mang ý nghĩa câu hỏi/yêu cầu bị bỏ sót. "
        "Nếu không còn phần nào bị bỏ sót, trả mảng rỗng."
    )

    raw = await llm_gateway.route_call(prompt, _COVERAGE_SCHEMA)
    parsed = json.loads(raw)
    spans = parsed.get("uncovered_spans") or []
    return Coverage(uncovered_spans=spans, status="partial" if spans else "complete")
