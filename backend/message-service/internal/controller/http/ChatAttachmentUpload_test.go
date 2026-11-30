package http

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/chatattachment"
	"iuh.fit/message-service/internal/domain"
)

type unusedChatUpload struct{ chatUploadService }

type verifiedChatUpload struct{ chatUploadService }

func (verifiedChatUpload) VerifyUploads(_ context.Context, _ chatattachment.Scope, _ []string) ([]domain.Attachment, error) {
	return []domain.Attachment{{ID: "server-attachment", StorageKey: chatattachment.Prefix + "tenant/file.png"}}, nil
}

type capturedChatMessage struct {
	domain.MessageService
	message *domain.Message
}

func (svc *capturedChatMessage) SendMessage(_ context.Context, msg *domain.Message) (*domain.Message, error) {
	svc.message = msg
	return msg, nil
}

func TestVerifiedChatSendUsesServerIdentityAndDoesNotTrustClientStatus(t *testing.T) {
	r := gin.New()
	svc := &capturedChatMessage{}
	ctrl := newMessageController(svc, nil)
	ctrl.chatUploads = verifiedChatUpload{}
	ctrl.chatReplyAccess = func(_ context.Context, tenant, user, conversation string) (string, int) {
		if tenant != "tenant" || user != "user" || conversation != "one" {
			t.Fatalf("unexpected identity: %s %s %s", tenant, user, conversation)
		}
		return "staff-member", http.StatusOK
	}
	ctrl.registerRoutes(r)
	req := httptest.NewRequest(http.MethodPost, "/api/v1/messages", strings.NewReader(`{
		"conversation_id":"one","direction":"OUTBOUND","sender_type":"BOT","sender_id":"spoofed","message_type":"MEDIA",
		"delivery_status":"DELIVERED","channel_message_id":"spoofed","attachment_upload_tokens":["token"]
	}`))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Tenant-Id", "tenant")
	req.Header.Set("X-User-Id", "user")
	res := httptest.NewRecorder()
	r.ServeHTTP(res, req)
	if res.Code != http.StatusCreated || svc.message == nil {
		t.Fatalf("got %d: %s", res.Code, res.Body.String())
	}
	if svc.message.SenderID != "staff-member" || svc.message.SenderType != domain.SenderAgent ||
		svc.message.DeliveryStatus != domain.DeliveryStatusPending || svc.message.ChannelMessageID != "" {
		t.Fatalf("client identity/status leaked into message: %+v", svc.message)
	}
}

func TestPrivateChatUploadHasNoInternalIdentityBypass(t *testing.T) {
	r := gin.New()
	ctrl := newMessageController(nil, nil)
	ctrl.chatUploads = &unusedChatUpload{}
	ctrl.chatReplyAccess = func(context.Context, string, string, string) (string, int) {
		return "", http.StatusNotFound
	}
	ctrl.registerRoutes(r)
	for _, test := range []struct {
		user   string
		status int
	}{
		{"", http.StatusUnauthorized}, {"agent", http.StatusNotFound},
	} {
		req := httptest.NewRequest(http.MethodPost, "/api/v1/messages/conversation/one/attachment-uploads", nil)
		req.Header.Set("X-Tenant-Id", "tenant")
		req.Header.Set("X-User-Id", test.user)
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)
		if res.Code != test.status {
			t.Fatalf("got %d, want %d", res.Code, test.status)
		}
	}
}

func TestLegacySendCannotAttachPrivateObjectDirectly(t *testing.T) {
	r := gin.New()
	NewMessageController(r, nil, nil)
	req := httptest.NewRequest(http.MethodPost, "/api/v1/messages", strings.NewReader(`{
	  "conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT","sender_id":"agent","message_type":"MEDIA",
	  "attachments":[{"storage_key":"chat/attachments/v2/tenant/object.png"}]
	}`))
	req.Header.Set("Content-Type", "application/json")
	res := httptest.NewRecorder()
	r.ServeHTTP(res, req)
	if res.Code != http.StatusBadRequest {
		t.Fatalf("got %d, want 400", res.Code)
	}
}

func TestClientCannotMarkLegacyAttachmentAsVerified(t *testing.T) {
	r := gin.New()
	svc := &capturedChatMessage{}
	ctrl := newMessageController(svc, nil)
	ctrl.registerRoutes(r)
	req := httptest.NewRequest(http.MethodPost, "/api/v1/messages", strings.NewReader(`{
	  "conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT","sender_id":"agent","message_type":"MEDIA",
	  "attachments":[{"storage_key":"chat/attachments/123e4567-e89b-12d3-a456-426614174000_a.png",
	    "legacy_verified":true,"LegacyVerified":true}]
	}`))
	req.Header.Set("Content-Type", "application/json")
	res := httptest.NewRecorder()
	r.ServeHTTP(res, req)
	if svc.message == nil || len(svc.message.Attachments) != 1 || svc.message.Attachments[0].LegacyVerified {
		t.Fatalf("client-controlled verification flag was accepted: %d %+v", res.Code, svc.message)
	}
}

type replyCapturingService struct {
	capturedChatMessage
	original *domain.Message
}

func (svc *replyCapturingService) FindByID(_ context.Context, id string) (*domain.Message, error) {
	if svc.original != nil && svc.original.ID == id {
		return svc.original, nil
	}
	return nil, nil
}

func agentRequest(t *testing.T, r *gin.Engine, body string) *httptest.ResponseRecorder {
	t.Helper()
	req := httptest.NewRequest(http.MethodPost, "/api/v1/messages", strings.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Tenant-Id", "tenant")
	req.Header.Set("X-User-Id", "user")
	res := httptest.NewRecorder()
	r.ServeHTTP(res, req)
	return res
}

func TestAgentCannotNameStoredFilesOnLegacySend(t *testing.T) {
	r := gin.New()
	svc := &capturedChatMessage{}
	ctrl := newMessageController(svc, nil)
	ctrl.chatUploads = &unusedChatUpload{}
	ctrl.registerRoutes(r)
	for _, attachment := range []string{
		`{"storage_key":"telegram/tenant/c/m/123e4567-e89b-12d3-a456-426614174000.jpg"}`,
		`{"file_url":"https://bucket.s3.amazonaws.com/other-tenant/file.pdf"}`,
	} {
		res := agentRequest(t, r, `{"conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT",
		  "sender_id":"agent","message_type":"MEDIA","attachments":[`+attachment+`]}`)
		if res.Code != http.StatusBadRequest || svc.message != nil {
			t.Fatalf("agent-supplied file was accepted: %d %s", res.Code, res.Body.String())
		}
	}
	if res := agentRequest(t, r, `{"conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT",
	  "sender_id":"agent","message_type":"TEXT","content":"hello"}`); res.Code != http.StatusCreated {
		t.Fatalf("plain text from an agent must still work: %d %s", res.Code, res.Body.String())
	}

	// With upload grants disabled the legacy upload stays available.
	legacy := gin.New()
	newMessageController(svc, nil).registerRoutes(legacy)
	if res := agentRequest(t, legacy, `{"conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT",
	  "sender_id":"agent","message_type":"MEDIA","attachments":[{"file_url":"https://bucket/x.pdf"}]}`); res.Code != http.StatusCreated {
		t.Fatalf("legacy upload with grants disabled: got %d", res.Code)
	}
}

func TestAgentReplyPreviewIsRebuiltFromStoredOriginal(t *testing.T) {
	r := gin.New()
	stored := []domain.Attachment{{ID: "real", StorageKey: chatattachment.Prefix + "tenant/real.png"}}
	svc := &replyCapturingService{original: &domain.Message{ID: "orig", TenantID: "tenant", ConversationID: "one",
		Content: "stored text", Attachments: stored}}
	newMessageController(svc, nil).registerRoutes(r)
	res := agentRequest(t, r, `{"conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT",
	  "sender_id":"agent","message_type":"TEXT","content":"answer",
	  "reply":{"original_message_id":"orig","content":"forged","attachments":[{"storage_key":"telegram/other/c/m/x.jpg"}]}}`)
	if res.Code != http.StatusCreated || svc.message == nil {
		t.Fatalf("got %d: %s", res.Code, res.Body.String())
	}
	reply := svc.message.Reply
	if reply.Content != "stored text" || len(reply.Attachments) != 1 || reply.Attachments[0].ID != "real" {
		t.Fatalf("reply was not rebuilt from the original: %+v", reply)
	}
	svc.message = nil
	if res := agentRequest(t, r, `{"conversation_id":"two","direction":"OUTBOUND","sender_type":"AGENT",
	  "sender_id":"agent","message_type":"TEXT","content":"x","reply":{"original_message_id":"orig"}}`); res.Code != http.StatusNotFound {
		t.Fatalf("reply to another conversation's message: got %d", res.Code)
	}
}

func TestVerifiedUploadsCanBeInternalNotesWithMentions(t *testing.T) {
	r := gin.New()
	svc := &replyCapturingService{original: &domain.Message{ID: "note", TenantID: "tenant", ConversationID: "one",
		IsInternal: true, Direction: domain.DirectionInternal,
		Attachments: []domain.Attachment{{ID: "n1", StorageKey: chatattachment.Prefix + "tenant/n.pdf"}}}}
	ctrl := newMessageController(svc, nil)
	ctrl.chatUploads = verifiedChatUpload{}
	ctrl.chatReplyAccess = func(context.Context, string, string, string) (string, int) { return "staff-member", http.StatusOK }
	ctrl.registerRoutes(r)
	res := agentRequest(t, r, `{"conversation_id":"one","direction":"INTERNAL","is_internal":true,"sender_type":"AGENT",
	  "sender_id":"spoofed","message_type":"MEDIA","attachment_upload_tokens":["token"],
	  "mentioned_agent_ids":["agent-2"],"reply":{"original_message_id":"note"}}`)
	if res.Code != http.StatusCreated || svc.message == nil {
		t.Fatalf("got %d: %s", res.Code, res.Body.String())
	}
	msg := svc.message
	if !msg.IsInternal || msg.Direction != domain.DirectionInternal || msg.SenderID != "staff-member" ||
		len(msg.MentionedAgentIDs) != 1 || msg.Reply.OriginalMessageID != "note" || len(msg.Reply.Attachments) != 1 {
		t.Fatalf("unexpected internal note: %+v", msg)
	}

	// A customer-facing message may not quote an internal note.
	svc.message = nil
	if res := agentRequest(t, r, `{"conversation_id":"one","direction":"OUTBOUND","sender_type":"AGENT",
	  "sender_id":"agent","message_type":"MEDIA","attachment_upload_tokens":["token"],
	  "reply":{"original_message_id":"note"}}`); res.Code != http.StatusNotFound || svc.message != nil {
		t.Fatalf("outbound reply to an internal note: got %d", res.Code)
	}
}
