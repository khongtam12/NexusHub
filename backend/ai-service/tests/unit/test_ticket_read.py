import httpx
import pytest
from pydantic import SecretStr

from app.application.conversations import read_task_processor as read


@pytest.mark.parametrize("camel", [False, True])
def test_facebook_service_signature_vector(monkeypatch, camel):
    # Same UTF-8 vector asserted on the actual outbound payload in FacebookServiceTest.
    monkeypatch.setattr(read.settings, "fin_ticket_ingress_secret", SecretStr("test-key"))
    fields = [("tenant_id", "tenantId", "tenant-1"), ("conversation_id", "conversationId", "conversation-1"),
              ("sender_id", "senderId", "contact-1"), ("sender_type", "senderType", "CUSTOMER"),
              ("is_internal", "isInternal", False), ("channel_message_id", "channelMessageId", "facebook:fb-1:mid-1")]
    m = {c if camel else s: value for s, c, value in fields}
    m.update(id="msg", direction="INBOUND", content="Xin chào",
             payload={"finTicketProof": "PtUsawgV9MzZ5syGOgsRSCfMPo0r7vQr1XLAyBxxNMQ"})
    def verified():
        return read.verified_message([m], "msg", "tenant-1", "conversation-1", "contact-1", m["content"], "fb-1")
    assert verified()
    m["content"] += "!"
    assert not verified()
    m["content"] = "Xin chào"
    m["sender_id" if camel else "senderId"] = "other"
    assert not verified()


@pytest.mark.parametrize("enabled,verified,live,params", [
    (False, True, True, {}), (True, False, True, {}), (True, True, False, {}),
    (True, True, True, {"contactId": "untrusted"}),
])
async def test_denial_never_contacts_service(monkeypatch, enabled, verified, live, params):
    monkeypatch.setattr(read.settings, "fin_ticket_read_enabled", enabled)
    monkeypatch.setattr(read.settings, "fin_ticket_read_secret", SecretStr("key"))
    async def forbidden(*args, **kwargs):
        pytest.fail("must not call service")
    monkeypatch.setattr(read.client, "get", forbidden)
    assert await read.lookup("tenant-a", "chat", "contact", verified=verified, live=live, params=params) == (
        "unavailable", read.UNAVAILABLE)


@pytest.mark.parametrize("status,expected", [(204, "absent"), (404, "unavailable"), (403, "unavailable"),
                                             (503, "unavailable"), (0, "unavailable")])
@pytest.mark.parametrize("tenant", ["tenant-a", "tenant-b"])
async def test_lookup_distinguishes_absence_from_failure(monkeypatch, status, expected, tenant):
    monkeypatch.setattr(read.settings, "fin_ticket_read_enabled", True)
    monkeypatch.setattr(read.settings, "fin_ticket_read_secret", SecretStr("key"))
    async def response(url, **kwargs):
        assert kwargs["params"]["tenant"] == tenant
        if status == 0:
            raise httpx.ReadTimeout("timeout")
        return httpx.Response(status, request=httpx.Request("GET", url))
    monkeypatch.setattr(read.client, "get", response)
    state, _ = await read.lookup(tenant, "chat", "contact", verified=True, live=True, params={})
    assert state == expected


@pytest.mark.parametrize("prefix,allowed", [
    ("facebook", True),
    ("telegram", True),
    ("widget", True),
    ("email", False),
])
def test_verified_message_accepts_signed_facebook_telegram_and_widget_prefixes(monkeypatch, prefix, allowed):
    import base64, hmac
    monkeypatch.setattr(read.settings, "fin_ticket_ingress_secret", SecretStr("test-key"))
    channel_msg_id = f"{prefix}:ch-1:ref-1"
    claim = "\n".join(("fin-ticket-v1", "tenant-1", "ch-1", "conv-1", "contact-1", channel_msg_id, "Xin chào"))
    proof = base64.urlsafe_b64encode(hmac.digest(b"test-key", claim.encode(), "sha256")).decode().rstrip("=")
    msg = {
        "id": "msg-1", "tenant_id": "tenant-1", "conversation_id": "conv-1",
        "sender_id": "contact-1", "sender_type": "CUSTOMER", "direction": "INBOUND",
        "is_internal": False, "content": "Xin chào", "channel_message_id": channel_msg_id,
        "payload": {"finTicketProof": proof},
    }
    assert read.verified_message([msg], "msg-1", "tenant-1", "conv-1", "contact-1", "Xin chào", "ch-1") is allowed
