import re
from uuid import UUID

import httpx
from redis.asyncio import Redis
from redis.exceptions import RedisError

from app.application import deployment_control
from app.application.conversations import read_task_processor as ticket_read
from app.application.conversations import ticket_confirmation as consent
from app.infrastructure.persistence import policy_store
from app.config.settings import settings
from app.domain.conversation.models import Track
from app.domain.deployment import DeploymentMode
from app.domain.pipeline import policy
from app.domain.pipeline.contracts import PolicyAction, PolicyCheckPreInput, RoutedTask
from app.infrastructure.http.client import client
from app.infrastructure.http import platform_gateway

CODE = "create_current_conversation_ticket"
ASK_TITLE = "Bạn mô tả ngắn gọn vấn đề cần hỗ trợ để mình chuyển cho bộ phận chăm sóc khách hàng nhé."
TOOL = {
    "track": "action",
    "description": (
        "Khách gặp vấn đề cần gửi yêu cầu hỗ trợ cho nhân viên xử lý trong cuộc trò chuyện hiện tại; "
        "không dùng cho câu hỏi thông tin chung hoặc hỏi tiến độ yêu cầu đã gửi."
    ),
    "param_schema": {"type": "object", "properties": {}, "additionalProperties": False},
}
EXAMPLES = [
    "Giúp mình với.",
    "Đơn mình quá hẹn ba ngày rồi, nhờ bên bạn kiểm tra giúp.",
    "Hàng giao bị lỗi, nhờ bộ phận hỗ trợ xử lý giúp mình.",
    "Tạo giúp mình một yêu cầu hỗ trợ.",
]

_VAGUE_REQUEST_PATTERNS = (
    r"^(tạo|mở|gửi|lập)( giúp mình| cho mình| giúp tôi| cho tôi)?( một| 1)?( phiếu| ticket| yêu cầu)( hỗ trợ)?( cho vấn đề này| này)?[.!?]*$",
    r"^(mình|tôi|em|anh|chị) muốn (tạo|mở|gửi)( một| 1)?( phiếu| ticket| yêu cầu)( hỗ trợ)?( cho vấn đề này)?[.!?]*$",
    r"^(giúp|hỗ trợ)( mình| tôi| em)?( với| nhé| ạ)?[.!?]*$",
    r"^(cần hỗ trợ|có vấn đề|gặp vấn đề|báo lỗi)[.!?]*$",
)


def title_command(text):
    return re.fullmatch(r"tạo phiếu[ \t]*:[ \t]*([^\r\n]*)", text.strip(), re.IGNORECASE)


def suggest_title(text: str) -> str | None:
    """Derive a concise, grounded draft title strictly from the customer's own message."""
    if not isinstance(text, str):
        return None
    cleaned = re.sub(r"\s+", " ", text).strip()
    if not cleaned:
        return None
    lowered = cleaned.casefold()
    if any(re.fullmatch(pattern, lowered) for pattern in _VAGUE_REQUEST_PATTERNS):
        return None
    if len(cleaned) < 8:
        return None
    return cleaned[:180].strip()


def _format_existing(number: int, status: str | None = None) -> str:
    label = ticket_read.LABELS.get(status or "")
    if label:
        return f"Cuộc trò chuyện này đã có yêu cầu hỗ trợ #{number} ({label}). Bạn có thể hỏi tiến độ ngay tại đây."
    return f"Cuộc trò chuyện này đã có yêu cầu hỗ trợ #{number}. Bạn có thể hỏi tiến độ ngay tại đây."


async def current(scope, deployment):
    tenant = UUID(scope.tenant)
    if not (settings.fin_ticket_write_enabled and settings.fin_ticket_write_secret.get_secret_value()
            and deployment.mode == DeploymentMode.LIVE and deployment.tenant_id == tenant
            and deployment.channel_id == scope.channel):
        return False
    mode = await deployment_control.resolve_mode(tenant, deployment.bot_version_id, deployment.channel_type, scope.channel)
    if mode != DeploymentMode.LIVE:
        return False
    try:
        entry = (await platform_gateway.get_conversation(scope.conversation, scope.tenant)).get("data") or {}
    except httpx.HTTPError:
        return False
    return (entry.get("tenantId") == scope.tenant and entry.get("contactId") == scope.contact
            and entry.get("channelId") == scope.channel and entry.get("status") == "BOT_HANDLED"
            and not entry.get("assignedAgentId"))


async def allowed(scope, deployment, title):
    # Writes cannot use the cached fallback policy used for informational replies.
    published = await policy_store.published(UUID(scope.tenant), deployment.bot_version_id)
    if published is None:
        return False
    task = RoutedTask(id="fin-write", task=CODE, track=Track.ACTION, confidence=1,
                      query="Tạo phiếu: " + title, params={"title": title})
    result = await policy.check_pre(PolicyCheckPreInput(task=task, policy_rules=published.rules))
    return result.action == PolicyAction.ALLOW


async def _check_ready(url: str, headers: dict[str, str], body: dict[str, str]):
    """Return ('ready', None), ('existing', message), or ('handoff', '')."""
    try:
        ready = await client.post(url + "/ready", headers=headers, json=body, timeout=4)
    except httpx.HTTPError:
        return "handoff", ""
    if ready.status_code == 204:
        return "ready", None
    if ready.status_code == 200:
        try:
            receipt = ready.json()
            number = receipt["ticketNumber"]
            status = receipt.get("status")
            if type(number) is int and number > 0:
                return "existing", _format_existing(number, status if isinstance(status, str) else None)
        except (ValueError, KeyError, TypeError):
            pass
    return "handoff", ""


async def _propose_title(scope, deployment, message_id: str, title: str, ttl: int):
    url = f"{settings.conversation_service_base_url}/internal/fin/tickets"
    headers = {"X-Fin-Write-Key": settings.fin_ticket_write_secret.get_secret_value()}
    body = dict(tenant=scope.tenant, conversation=scope.conversation, contact=scope.contact)
    if not await allowed(scope, deployment, title):
        return "handoff", ""
    ready_state, ready_msg = await _check_ready(url, headers, body)
    if ready_state != "ready":
        return ready_state, ready_msg or ""
    try:
        async with Redis.from_url(f"redis://{settings.redis_addr}") as redis:
            offer = await consent.propose(redis, scope, message_id, title, ttl_seconds=ttl, verified=True, live=True)
    except RedisError:
        return "handoff", ""
    if offer is None:
        return "needs_confirm", "Hiện đã có yêu cầu đang chờ xác nhận. Bạn hãy dùng mã trong tin trước để gửi hoặc hủy nhé."
    return "needs_confirm", offer.prompt()


async def mark_awaiting_title(scope, message_id: str, ttl: int, *, verified: bool, live: bool) -> bool:
    try:
        async with Redis.from_url(f"redis://{settings.redis_addr}") as redis:
            return await consent.mark_awaiting_title(
                redis, scope, message_id, ttl_seconds=ttl, verified=verified, live=live
            )
    except RedisError:
        return False


async def pending_reminder(scope, text: str, *, verified: bool, live: bool) -> tuple[str, str] | None:
    ack = " ".join(text.strip().rstrip(".!").casefold().split())
    if not verified or not live or ack not in {"ừ", "ừm", "ok", "okay", "đồng ý", "vâng", "dạ"}:
        return None
    try:
        async with Redis.from_url(f"redis://{settings.redis_addr}") as redis:
            code = await consent.pending_code(redis, scope)
    except RedisError:
        return "reminder_lookup_unavailable", "Mình chưa thể xử lý phản hồi này lúc này. Bạn vui lòng thử lại sau nhé."
    if code:
        return "needs_confirm", f'Mình chưa gửi yêu cầu. Để gửi, hãy trả lời “Gửi {code}”. Nếu không muốn gửi, trả lời “Hủy {code}”.'
    return None


async def consume_awaiting_title(scope, message_id: str, *, verified: bool, live: bool) -> bool:
    try:
        async with Redis.from_url(f"redis://{settings.redis_addr}") as redis:
            return await consent.consume_awaiting_title(
                redis, scope, message_id, verified=verified, live=live
            )
    except RedisError:
        return False


async def prepare_from_turn(scope, deployment, message_id, text, *, verified):
    if not verified or not message_id or not await current(scope, deployment):
        return "suppressed", "", None
    url = f"{settings.conversation_service_base_url}/internal/fin/tickets"
    headers = {"X-Fin-Write-Key": settings.fin_ticket_write_secret.get_secret_value()}
    body = dict(tenant=scope.tenant, conversation=scope.conversation, contact=scope.contact)
    ready_state, ready_msg = await _check_ready(url, headers, body)
    if ready_state != "ready":
        return ready_state, ready_msg or "", None
    title = suggest_title(text)
    if not title:
        return "needs_info", ASK_TITLE, None
    if not await allowed(scope, deployment, title):
        return "policy_pre_escalate", "", None
    return "needs_confirm", consent.prompt_text(title, consent.CODE_PLACEHOLDER), title


async def commit_proposal(scope, message_id: str, title: str, ttl: int, *, verified: bool, live: bool):
    try:
        async with Redis.from_url(f"redis://{settings.redis_addr}") as redis:
            offer = await consent.propose(redis, scope, message_id, title, ttl_seconds=ttl, verified=verified, live=live)
    except RedisError:
        return "handoff", ""
    if offer is None:
        return "needs_confirm", "Hiện đã có yêu cầu đang chờ xác nhận. Bạn hãy dùng mã trong tin trước để gửi hoặc hủy nhé."
    return "needs_confirm", offer.prompt()


async def propose_from_turn(scope, deployment, message_id, text, ttl, *, verified):
    state, msg, title = await prepare_from_turn(scope, deployment, message_id, text, verified=verified)
    if state == "needs_info":
        await mark_awaiting_title(scope, message_id, ttl, verified=verified, live=True)
        return state, msg
    if state != "needs_confirm" or not title:
        return state, msg
    return await commit_proposal(scope, message_id, title, ttl, verified=verified, live=True)


async def execute(scope, deployment, message_id, text, ttl, *, verified):
    if not verified or not message_id or not await current(scope, deployment):
        return "suppressed", ""
    url = f"{settings.conversation_service_base_url}/internal/fin/tickets"
    headers = {"X-Fin-Write-Key": settings.fin_ticket_write_secret.get_secret_value()}
    body = dict(tenant=scope.tenant, conversation=scope.conversation, contact=scope.contact)
    title_match = title_command(text)
    if title_match:
        title = title_match[1].strip()
        if not 1 <= len(title) <= 200:
            return "needs_info", ASK_TITLE
        return await _propose_title(scope, deployment, message_id, title, ttl)
    cmd = consent.command(text)
    if cmd is None:
        return "needs_info", ASK_TITLE
    cancel = consent.is_cancel(cmd)
    try:
        async with Redis.from_url(f"redis://{settings.redis_addr}") as redis:
            preview = await consent.preview(redis, scope, message_id, cmd[2])
            if preview and not cancel and not await allowed(scope, deployment, preview.title):
                return "handoff", ""
            offer = (await consent.claim(redis, scope, message_id, text, verified=True, live=True,
                                         expected_action_id=preview.action_id)) if preview else None
    except RedisError:
        return "handoff", ""
    if offer is None:
        return "unavailable", "Mã xác nhận không còn hiệu lực. Bạn có thể hỏi tiến độ yêu cầu hoặc nhắn lại vấn đề để gửi lại nhé."
    if cancel:
        return "cancelled", "Đã hủy yêu cầu hỗ trợ. Nếu cần đổi nội dung, bạn cứ nhắn lại vấn đề của mình nhé."
    # At most one retry, using exactly the same stored action ID even after a lost response.
    for _ in range(2):
        if not await current(scope, deployment) or not await allowed(scope, deployment, offer.title):
            return "handoff", ""
        try:
            response = await client.post(url, headers=headers, json=dict(body, actionId=offer.action_id,
                                         title=offer.title), timeout=4)
            if response.status_code >= 500:
                continue
            if response.status_code != 200:
                return "handoff", ""
            receipt = response.json()
            number, created = receipt["ticketNumber"], receipt["created"]
            if type(number) is not int or number <= 0 or type(created) is not bool:
                break
            return ("created", f"Mình đã ghi nhận yêu cầu hỗ trợ #{number}. Bạn có thể hỏi tiến độ ngay tại đây.") if created else (
                "existing", _format_existing(number, receipt.get("status") if isinstance(receipt.get("status"), str) else None))
        except httpx.TransportError:
            continue
        except (ValueError, KeyError, TypeError):
            break
    return "unknown", "Mình chưa xác nhận được yêu cầu đã được ghi nhận hay chưa. Bạn có thể hỏi tiến độ ngay tại đây để kiểm tra."
