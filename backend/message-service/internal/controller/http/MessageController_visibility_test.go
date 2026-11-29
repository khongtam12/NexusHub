package http

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/domain"
)

func TestHistoryRejectsInvisibleConversationBeforeReadingMessages(t *testing.T) {
	r := gin.New()
	var service domain.MessageService // A rejected request must not call storage.
	called := false
	NewMessageController(r, service, func(_ context.Context, tenant, user, conversation string) bool {
		called = true
		if tenant != "workspace" || user != "staff-user" || conversation != "conversation" {
			t.Fatalf("unexpected visibility lookup: %q, %q, %q", tenant, user, conversation)
		}
		return false
	})
	req := httptest.NewRequest(http.MethodGet, "/api/v1/messages/conversation/conversation", nil)
	req.Header.Set("X-Tenant-Id", "workspace")
	req.Header.Set("X-User-Id", "staff-user")
	res := httptest.NewRecorder()
	r.ServeHTTP(res, req)
	if !called || res.Code != http.StatusNotFound {
		t.Fatalf("expected visibility check and 404, got called=%v status=%d", called, res.Code)
	}
}
