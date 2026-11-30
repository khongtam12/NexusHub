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
