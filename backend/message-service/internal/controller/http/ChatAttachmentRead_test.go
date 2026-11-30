package http

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/chatattachment"
	"iuh.fit/message-service/internal/domain"
)

type chatReadMessage struct {
	domain.MessageService
	row *domain.Message
}

func (svc chatReadMessage) FindByID(_ context.Context, id string) (*domain.Message, error) {
	if id != svc.row.ID {
		return nil, nil
	}
	return svc.row, nil
}

type chatReadSigner func(tenant, key string)

func (sign chatReadSigner) SignRead(_ context.Context, tenant, key string) (chatattachment.ReadGrant, error) {
	sign(tenant, key)
	return chatattachment.ReadGrant{URL: "https://storage.example/signed", ExpiresAt: time.Now().Add(time.Minute)}, nil
}

func TestChatAttachmentReadFollowsCurrentVisibilityNotUploader(t *testing.T) {
	key := chatattachment.Prefix + "team/attachment.png"
	msg := &domain.Message{
		ID: "msg", TenantID: "team", ConversationID: "conv", SenderID: "original-agent",
		Direction: domain.DirectionOutbound, SenderType: domain.SenderAgent,
		Attachments: []domain.Attachment{
			{ID: "private-image", StorageKey: key, MimeType: "image/png"},
			{ID: "other-tenant", StorageKey: chatattachment.Prefix + "other/file.png", MimeType: "image/png"},
			{ID: "legacy", StorageKey: "chat/attachments/legacy.png", MimeType: "image/png"},
		},
	}
	ctrl := newMessageController(chatReadMessage{row: msg}, func(_ context.Context, tenant, user, conversation string) bool {
		return tenant == "team" && user == "new-assignee" && conversation == "conv"
	})
	calls := 0
	ctrl.chatReads = chatReadSigner(func(tenant, object string) {
		calls++
		if tenant != "team" || object != key {
			t.Fatalf("signed wrong storage scope: %s %s", tenant, object)
		}
	})
	r := gin.New()
	ctrl.registerRoutes(r)
	for _, tc := range []struct {
		name, tenant, user, msgID string
		internal                  bool
		status                    int
	}{
		{"no identity", "team", "", "msg", false, 401},
		{"other tenant", "other", "new-assignee", "msg", false, 404},
		{"old assignee no longer has visibility", "team", "original-agent", "msg", false, 404},
		{"new assignee can see old image", "team", "new-assignee", "msg", false, 200},
		{"no such message", "team", "new-assignee", "missing", false, 404},
		{"internal note", "team", "new-assignee", "msg", true, 404},
	} {
		t.Run(tc.name, func(t *testing.T) {
			msg.IsInternal = tc.internal
			req := httptest.NewRequest(http.MethodGet, "/api/v1/messages/by-id/"+tc.msgID+"/attachment-urls?key=ignored", nil)
			req.Header.Set("X-Tenant-Id", tc.tenant)
			req.Header.Set("X-User-Id", tc.user)
			res := httptest.NewRecorder()
			r.ServeHTTP(res, req)
			if res.Code != tc.status || res.Header().Get("Cache-Control") != "no-store" {
				t.Fatalf("got %d, want %d (and no-store): %s", res.Code, tc.status, res.Body.String())
			}
			if tc.status == 200 && (!strings.Contains(res.Body.String(), `"id":"private-image"`) ||
				strings.Contains(res.Body.String(), key) || strings.Contains(res.Body.String(), "legacy")) {
				t.Fatalf("unexpected signed links response: %s", res.Body.String())
			}
		})
	}
	if calls != 1 {
		t.Fatalf("signed %d objects; expected exactly one", calls)
	}
}
