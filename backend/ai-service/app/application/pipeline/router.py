

from __future__ import annotations

import json
import math

from app.application.ports.pipeline import EmbeddingTask, get_pipeline_dependencies
from app.domain.conversation.models import CoverageStatus, Track, UncoveredSpan
from app.domain.pipeline.contracts import (
    Coverage,
    RouteResult,
    RouterExample,
    RouterInput,
    RoutedTask,
    Signals,
)

_INFO_CONFIDENCE = 0.85


def _group_examples_by_tool(examples: list[RouterExample]) -> dict[str, list[str]]:
    grouped: dict[str, list[str]] = {}
    for e in examples:
        grouped.setdefault(e.tool_code, []).append(e.sample_text)
    return grouped


def _build_route_schema(tool_codes: list[str]) -> dict:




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





    tools_block_lines = []
    for code, examples in grouped_examples.items():
        param_names = list(data.tool_param_schemas.get(code, {}).get("properties", {}))
        suffix = f" (tham số cần trích, đúng tên: {', '.join(param_names)})" if param_names else ""
        tools_block_lines.append(f"- {code}{suffix}: " + " | ".join(examples))
    tools_block = "\n".join(tools_block_lines) or "(không có tool nào)"
    open_tasks_block = (
        "\n".join(f"- task {t.id} đang ở trạng thái {t.status.value}" for t in data.open_tasks)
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
        'tool, hoáº·c "unknown".\n'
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
        example_vec = await get_pipeline_dependencies().llm.embed_text(example, EmbeddingTask.DOCUMENT)
        scores.append(_cosine(text_vec, example_vec))
    return max(scores)


async def route(data: RouterInput) -> RouteResult:
    grouped_examples = _group_examples_by_tool(data.router_examples)
    schema = _build_route_schema(sorted(grouped_examples))
    prompt = _build_route_prompt(data, grouped_examples)

    llm = get_pipeline_dependencies().llm
    raw = await llm.route_call(prompt, schema)
    parsed = json.loads(raw)

    text_vec: list[float] | None = None
    tasks: list[RoutedTask] = []
    for t in parsed["tasks"]:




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
                text_vec = await llm.embed_text(
                    data.redacted_text, EmbeddingTask.QUERY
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

    raw = await get_pipeline_dependencies().llm.route_call(prompt, _COVERAGE_SCHEMA)
    parsed = json.loads(raw)
    spans = [UncoveredSpan(text=text) for text in parsed.get("uncovered_spans") or []]
    return Coverage(
        uncovered_spans=spans,
        status=CoverageStatus.PARTIAL if spans else CoverageStatus.COMPLETE,
    )
