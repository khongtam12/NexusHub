"""M2 demo content — mock tool data + few-shot router examples for the 5
READ/ACTION tools (scope-v0.1.md §3.2/§3.3, schema-v0.1.md §3.2/§3.4).

Not application code: this is the raw content that `app/ingestion/seed.py`
(build-plan-v0.1.md task 2.4, not yet written) will load into
ToolDefinition/RouterExample rows. INFO track (use case #1-3) needs no
entry here — it has no tool_code (schema §3.4).

One demo end-user throughout, consistent with the pricing doc
(seed_data/kb/pricing.md): gói Pro, 490.000đ/tháng.
"""

DEMO_END_USER_ID = "demo-end-user-1"

# tool_code -> {description, tier, connector_kind, param_schema, sample_request, sample_response}
# connector_kind is always MOCK in v0.1 (scope-v0.1.md §7) — hard-coded
# response, no HTTP client, no secret.
#
# param_schema (schema-v0.1.md §3.2, "validate slot", missing from the
# original M2 pass — added 2026-08-18 while planning build-plan task 3.2,
# Router needs it for slot validation/completeness): only the fields a
# Router must extract FROM THE END-USER'S MESSAGE. `end_user_id` is never a
# schema field here — it's always injected from the authenticated session,
# never parsed out of free text.
TOOL_MOCK_DATA: dict[str, dict] = {
    "get_invoices": {
        "description": "Tra hoá đơn / lịch sử thanh toán",
        "tier": 0,
        "connector_kind": "MOCK",
        "param_schema": {"type": "object", "properties": {}, "required": []},
        "reversible": True,
        "idempotency_required": False,
        "sample_request": {"end_user_id": DEMO_END_USER_ID},
        "sample_response": [
            {
                "period": "2026-07",
                "amount": 490_000,
                "paid_at": "2026-07-05T09:12:00Z",
                "status": "PAID",
            },
            {
                "period": "2026-06",
                "amount": 490_000,
                "paid_at": "2026-06-05T08:47:00Z",
                "status": "PAID",
            },
            {
                "period": "2026-05",
                "amount": 490_000,
                "paid_at": "2026-05-06T10:03:00Z",
                "status": "PAID",
            },
        ],
    },
    "get_subscription": {
        "description": "Tra gói hiện tại + ngày gia hạn",
        "tier": 0,
        "connector_kind": "MOCK",
        "param_schema": {"type": "object", "properties": {}, "required": []},
        "reversible": True,
        "idempotency_required": False,
        "sample_request": {"end_user_id": DEMO_END_USER_ID},
        "sample_response": {
            "plan_name": "Pro",
            "price": 490_000,
            "billing_cycle": "MONTHLY",
            "renewal_date": "2026-08-05T00:00:00Z",
            "status": "ACTIVE",
        },
    },
    "get_account_status": {
        "description": "Tra trạng thái tài khoản",
        "tier": 0,
        "connector_kind": "MOCK",
        "param_schema": {"type": "object", "properties": {}, "required": []},
        "reversible": True,
        "idempotency_required": False,
        "sample_request": {"end_user_id": DEMO_END_USER_ID},
        "sample_response": {
            "status": "ACTIVE",
            "locked_reason": None,
        },
    },
    "update_notification_email": {
        "description": "Đổi email nhận thông báo (không phải email đăng nhập — xem scope-v0.1.md §3.3 điểm cố ý)",
        "tier": 1,
        "connector_kind": "MOCK",
        "param_schema": {
            "type": "object",
            "properties": {"email": {"type": "string", "format": "email"}},
            "required": ["email"],
        },
        "reversible": True,
        "idempotency_required": True,
        "sample_request": {"end_user_id": DEMO_END_USER_ID, "email": "new-address@example.com"},
        "sample_response": {
            "success": True,
            "new_notification_email": "new-address@example.com",
        },
    },
    "send_password_reset_link": {
        "description": "Gửi lại link đặt lại mật khẩu qua kênh đã xác thực sẵn — không tự đổi mật khẩu",
        "tier": 1,
        "connector_kind": "MOCK",
        "param_schema": {"type": "object", "properties": {}, "required": []},
        "reversible": True,
        "idempotency_required": True,
        "sample_request": {"end_user_id": DEMO_END_USER_ID},
        "sample_response": {
            "success": True,
            "sent_to_masked_email": "n***@example.com",
        },
    },
}

# tool_code -> few-shot sample sentences (RouterExample.example_text,
# schema §3.4). source=SEEDED for all — this is bootstrap content for the
# demo tenant, not agent-curated (schema §3.4, §10 cold-start).
ROUTER_EXAMPLES: dict[str, list[str]] = {
    "get_invoices": [
        "hoá đơn tháng 7 của tôi bao nhiêu",
        "cho tôi xem lịch sử thanh toán",
        "tháng trước tôi đã trả bao nhiêu tiền",
        "gửi lại hoá đơn gần nhất cho tôi",
    ],
    "get_subscription": [
        "tôi đang dùng gói gì",
        "khi nào gói của tôi hết hạn",
        "ngày gia hạn tiếp theo là bao giờ",
        "tôi đang trả bao nhiêu mỗi tháng",
    ],
    "get_account_status": [
        "tài khoản tôi có bị khoá không",
        "sao tôi không đăng nhập được, tài khoản có vấn đề gì không",
        "kiểm tra giúp tôi trạng thái tài khoản",
        "tài khoản của tôi còn hoạt động không",
    ],
    "update_notification_email": [
        "đổi email nhận thông báo sang địa chỉ khác",
        "tôi muốn nhận thông báo ở email mới",
        "cập nhật email nhận tin nhắn hệ thống giúp tôi",
        "đổi giúp tôi email nhận noti sang abc@xyz.com",
    ],
    "send_password_reset_link": [
        "quên mật khẩu rồi, gửi lại giúp tôi",
        "tôi không đăng nhập được, cho tôi link đặt lại mật khẩu",
        "gửi link reset password vào email của tôi",
        "làm sao để đổi mật khẩu khi quên mật khẩu cũ",
    ],
}
