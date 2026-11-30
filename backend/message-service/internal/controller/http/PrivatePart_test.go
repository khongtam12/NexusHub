package http

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/domain"
)

type privatePartService struct {
	domain.MessageService
	remember func(string, string, string, string) (bool, error)
}

func (s privatePartService) RememberPrivatePart(_ context.Context, message, tenant, conversation, mid string) (bool, error) {
	return s.remember(message, tenant, conversation, mid)
}

func TestRememberPrivatePartRequiresInternalToken(t *testing.T) {
	t.Setenv("STORAGE_INTERNAL_TOKEN", "test-service-token")
	calls := 0
	svc := privatePartService{remember: func(message, tenant, conversation, mid string) (bool, error) {
		calls++
		if message != "message" || tenant != "tenant" ||
			(mid != "facebook:channel:mid" && mid != "instagram:channel:mid") {
			t.Fatal("incorrect write scope")
		}
		return conversation == "conversation", nil
	}}
	router := gin.New()
	(&MessageController{service: svc}).registerRoutes(router)
	for _, tc := range []struct {
		token, conversation, path, platform string
		status                              int
	}{
		{"", "conversation", "private-parts", "instagram", http.StatusForbidden},
		{"wrong", "conversation", "private-parts", "instagram", http.StatusForbidden},
		{"test-service-token", "other-conversation", "private-parts", "instagram", http.StatusNotFound},
		{"test-service-token", "conversation", "private-parts", "instagram", http.StatusNoContent},
		{"test-service-token", "conversation", "facebook-parts", "facebook", http.StatusNoContent},
		{"test-service-token", "conversation", "private-parts", "telegram", http.StatusBadRequest},
	} {
		req := httptest.NewRequest(http.MethodPost, "/internal/messages/message/"+tc.path,
			strings.NewReader(`{"tenant_id":"tenant","conversation_id":"`+tc.conversation+`","channel_message_id":"`+tc.platform+`:channel:mid"}`))
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-Internal-Service-Token", tc.token)
		rec := httptest.NewRecorder()
		router.ServeHTTP(rec, req)
		if rec.Code != tc.status {
			t.Errorf("expected %d, got %d", tc.status, rec.Code)
		}
	}
	if calls != 3 {
		t.Fatalf("expected only authenticated writes, got %d", calls)
	}
}
