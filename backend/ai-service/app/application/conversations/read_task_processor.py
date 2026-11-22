import base64
import hmac
from datetime import datetime, timedelta, timezone

import httpx

from app.config.settings import settings
from app.infrastructure.http.client import client

CODE = "get_current_conversation_ticket_status"
TOOL = {"track": "read", "param_schema": {"type": "object", "properties": {}, "additionalProperties": False},
        "description": "Chỉ tra trạng thái yêu cầu hỗ trợ (phiếu) của chính cuộc trò chuyện hiện tại; không tra vận đơn và không liệt kê tất cả yêu cầu."}
EXAMPLES = ["Hôm qua mình báo chưa nhận được hàng, bên bạn xử lý tới đâu rồi?",
            "Phiếu hỗ trợ của cuộc trò chuyện này đang ở trạng thái nào?",
            "Kiểm tra tiến độ yêu cầu này giúp mình."]
UNAVAILABLE = "Mình chưa kiểm tra được tiến độ yêu cầu hỗ trợ lúc này."
CLARIFY = "Hiện mình chỉ có thể kiểm tra yêu cầu hỗ trợ trong cuộc trò chuyện này. Bạn muốn xem tiến độ yêu cầu này không?"


def broad_request(text):
    return any(p in text.casefold() for p in ("tất cả", "các yêu cầu", "các phiếu", "all my tickets", "my tickets"))
LABELS = {"SUBMITTED": "đã tiếp nhận", "IN_PROGRESS": "đang xử lý",
          "WAITING_ON_CUSTOMER": "đang chờ phản hồi của bạn", "RESOLVED": "đã giải quyết"}


def _history_field(message, snake, camel):
    """GET history uses snake_case. Reject ambiguous identity data rather than guessing."""
    if snake in message and camel in message:
        if type(message[snake]) is not type(message[camel]) or message[snake] != message[camel]:
            return None
    return message.get(snake, message.get(camel))


def verified_message(messages, message_id, tenant, conversation, contact, text, channel):
    key = settings.fin_ticket_ingress_secret.get_secret_value()
    if not key:
        return False
    def valid_proof(m):
        external_id = _history_field(m, "channel_message_id", "channelMessageId")
        allowed_prefixes = (f"facebook:{channel}:", f"telegram:{channel}:", f"widget:{channel}:")
        if not isinstance(external_id, str) or not external_id.startswith(allowed_prefixes):
            return False
        claim = "\n".join(("fin-ticket-v1", tenant, channel, conversation, contact, external_id, text))
        expected = base64.urlsafe_b64encode(hmac.digest(key.encode(), claim.encode(), "sha256")).rstrip(b"=")
        payload = m.get("payload")
        proof = payload.get("finTicketProof") if isinstance(payload, dict) else None
        return isinstance(proof, str) and hmac.compare_digest(proof.encode(), expected)
    return any(isinstance(m, dict) and m.get("id") == message_id and _history_field(m, "tenant_id", "tenantId") == tenant
               and _history_field(m, "conversation_id", "conversationId") == conversation
               and _history_field(m, "sender_id", "senderId") == contact and m.get("direction") == "INBOUND"
               and _history_field(m, "sender_type", "senderType") == "CUSTOMER"
               and _history_field(m, "is_internal", "isInternal") is False
               and m.get("content") == text and valid_proof(m) for m in messages)


async def lookup(tenant, conversation, contact, *, verified, live, params):
    secret = settings.fin_ticket_read_secret.get_secret_value()
    if not (settings.fin_ticket_read_enabled and tenant and verified and live and contact and secret) or params:
        return "unavailable", UNAVAILABLE
    try:
        r = await client.get(f"{settings.conversation_service_base_url}/internal/fin/current-ticket",
                             params={"tenant": str(tenant), "conversation": conversation, "contact": contact},
                             headers={"X-Fin-Read-Key": secret}, timeout=3.0)
        if r.status_code == 204:
            return "absent", "Mình chưa thấy yêu cầu hỗ trợ nào trong cuộc trò chuyện này."
        r.raise_for_status()
        data = r.json()
        number, label = data["ticketNumber"], LABELS[data["status"]]
        if type(number) is not int or number < 1:
            return "unavailable", UNAVAILABLE
        timestamp = datetime.fromisoformat(data["updatedAt"].replace("Z", "+00:00"))
        if timestamp.tzinfo is None:
            return "unavailable", UNAVAILABLE
        local = timestamp.astimezone(timezone(timedelta(hours=7)))
        return "found", f"Yêu cầu hỗ trợ #{number}: {label}. Cập nhật: {local:%H:%M %d/%m/%Y} (UTC+7)."
    except (httpx.HTTPError, KeyError, TypeError, ValueError, AttributeError):
        return "unavailable", UNAVAILABLE
