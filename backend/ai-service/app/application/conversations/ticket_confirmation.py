
from dataclasses import dataclass
from hashlib import sha256
import json
import re
import secrets
from uuid import uuid4


@dataclass(frozen=True)
class TicketScope:
    tenant: str
    channel: str
    conversation: str
    contact: str

    def key(self):
        fields = (self.tenant, self.channel, self.conversation, self.contact)
        if not all(isinstance(x, str) and x.strip() for x in fields):
            raise ValueError("Missing verified ticket scope")
        return "fin:create-ticket:v1:" + sha256(json.dumps(fields).encode()).hexdigest()

    def title_key(self):
        fields = (self.tenant, self.channel, self.conversation, self.contact)
        if not all(isinstance(x, str) and x.strip() for x in fields):
            raise ValueError("Missing verified ticket scope")
        return "fin:await-ticket-title:v1:" + sha256(json.dumps(fields).encode()).hexdigest()


CODE_PLACEHOLDER = "[mã]"


def prompt_text(title: str, code: str = CODE_PLACEHOLDER) -> str:
    return (f'Mình có thể chuyển yêu cầu hỗ trợ với nội dung: “{title}”. '
            f'Để đổi nội dung hoặc không gửi, trả lời “Hủy {code}”. '
            f'Nếu bạn đồng ý gửi, trả lời đúng dòng sau:\nGửi {code}')


@dataclass(frozen=True)
class Confirmation:
    title: str
    code: str
    action_id: str

    def prompt(self):
        return prompt_text(self.title, self.code)


# Returning the existing challenge on redelivery must not extend the deadline.
_PROPOSE = """
local prior = redis.call('GET', KEYS[1])
if prior then
    local old = cjson.decode(prior)
    local new = cjson.decode(ARGV[1])
    if old.message == new.message and old.title == new.title then return prior end
    return false
end
redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
return ARGV[1]
"""

_CLAIM = """
local prior = redis.call('GET', KEYS[1])
if not prior then return false end
local proposal = cjson.decode(prior)
if proposal.message == ARGV[1] or proposal.code ~= ARGV[2] then return false end
if ARGV[3] ~= '' and proposal.action_id ~= ARGV[3] then return false end
redis.call('DEL', KEYS[1])
return prior
"""


async def propose(client, scope: TicketScope, message_id: str, title: str, *,
                  ttl_seconds: int, verified: bool, live: bool) -> Confirmation | None:
    if not (verified and live and message_id):
        return None
    if not isinstance(title, str) or not 1 <= len(title.strip()) <= 200:
        raise ValueError("Ticket title required (maximum 200 characters)")
    if type(ttl_seconds) is not int or ttl_seconds <= 0:
        raise ValueError("Positive confirmation TTL required")
    title = title.strip()
    payload = json.dumps(dict(message=message_id, title=title, code=secrets.token_hex(3).upper(), action_id=str(uuid4())))
    raw = await client.eval(_PROPOSE, 1, scope.key(), payload, ttl_seconds)
    if not raw:
        return None
    stored = json.loads(raw)
    return Confirmation(stored["title"], stored["code"], stored["action_id"])


def command(text):
    return re.fullmatch(r"(gửi|xác nhận|hủy|huỷ)[ \t]+([0-9a-f]{6,10})[.!]?", text.strip().casefold())


def is_cancel(match) -> bool:
    return bool(match) and match[1] in ("hủy", "huỷ")


def redact_codes(text):
    return re.sub(r"(?i)\b(gửi|xác nhận|hủy|huỷ)[ \t]+[0-9a-f]{6,10}\b", r"\1 [mã]", text)


async def claim(client, scope: TicketScope, message_id: str, raw_text: str, *,
                verified: bool, live: bool, expected_action_id: str = "") -> Confirmation | None:
    """Consume a confirmation or cancellation; only the confirm command may lead to a write."""
    if not (verified and live and message_id):
        return None
    match = command(raw_text)
    if not match:
        return None
    raw = await client.eval(_CLAIM, 1, scope.key(), message_id, match[2].upper(), expected_action_id)
    if not raw:
        return None
    stored = json.loads(raw)
    return Confirmation(stored["title"], stored["code"], stored["action_id"])


_MARK_AWAITING_TITLE = """
local prior = redis.call('GET', KEYS[1])
if prior then
    if prior == ARGV[1] then return 1 end
    return 0
end
redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
return 1
"""

_CONSUME_AWAITING_TITLE = """
local prior = redis.call('GET', KEYS[1])
if not prior or prior == ARGV[1] then return 0 end
redis.call('DEL', KEYS[1])
return 1
"""


async def mark_awaiting_title(client, scope: TicketScope, message_id: str, *,
                              ttl_seconds: int, verified: bool, live: bool) -> bool:
    if not (verified and live and message_id) or type(ttl_seconds) is not int or ttl_seconds <= 0:
        return False
    return bool(await client.eval(_MARK_AWAITING_TITLE, 1, scope.title_key(), message_id, ttl_seconds))


async def consume_awaiting_title(client, scope: TicketScope, message_id: str, *,
                                 verified: bool, live: bool) -> bool:
    if not (verified and live and message_id):
        return False
    return bool(await client.eval(_CONSUME_AWAITING_TITLE, 1, scope.title_key(), message_id))


async def pending_code(client, scope: TicketScope) -> str | None:
    raw = await client.get(scope.key())
    return json.loads(raw)["code"] if raw else None


async def preview(client, scope, message_id, code):
    raw = await client.get(scope.key())
    if raw:
        stored = json.loads(raw)
        if stored["message"] != message_id and secrets.compare_digest(stored["code"], code.upper()):
            return Confirmation(stored["title"], stored["code"], stored["action_id"])
    return None
