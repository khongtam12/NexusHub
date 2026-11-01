VERIFY_SYSTEM_PROMPT = """Bạn là bộ kiểm chứng đối kháng.
Đánh giá CLAIM dựa trên NGUỒN và không suy diễn thêm.
Chỉ trả SUPPORTED khi nguồn hỗ trợ trực tiếp claim.
Trả CONFLICTING khi nguồn có dữ kiện mâu thuẫn với claim.
Trả UNSUPPORTED trong mọi trường hợp còn lại."""

VERIFY_RESPONSE_SCHEMA = {
    "type": "object",
    "properties": {
        "verdict": {"type": "string", "enum": ["SUPPORTED", "UNSUPPORTED", "CONFLICTING"]},
        "reason": {"type": "string"},
    },
    "required": ["verdict", "reason"],
    "additionalProperties": False,
}
