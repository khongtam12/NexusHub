package http

import (
	"context"
	"encoding/json"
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
	rows map[string]*domain.Message
}

func (svc chatReadMessage) FindByID(_ context.Context, id string) (*domain.Message, error) {
	return svc.rows[id], nil
}

type chatReadSigner func(tenant string, att domain.Attachment)

func (sign chatReadSigner) SignAttachment(_ context.Context, tenant string, att domain.Attachment) (chatattachment.ReadGrant, error) {
	sign(tenant, att)
	return chatattachment.ReadGrant{URL: "https://storage.example/signed/" + att.ID, ExpiresAt: time.Now().Add(time.Minute)}, nil
}

const legacyUUID = "123e4567-e89b-12d3-a456-426614174000"

func readTestController(t *testing.T, rows map[string]*domain.Message, signed *[]string) *gin.Engine {
	t.Helper()
	ctrl := newMessageController(chatReadMessage{rows: rows}, func(_ context.Context, tenant, user, conversation string) bool {
		return tenant == "team" && user == "new-assignee" && conversation == "conv"
	})
	ctrl.chatReads = chatReadSigner(func(tenant string, att domain.Attachment) {
		if tenant != "team" {
			t.Fatalf("signed for wrong tenant %q", tenant)
		}
		*signed = append(*signed, att.StorageKey)
	})
	r := gin.New()
	ctrl.registerRoutes(r)
	return r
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
	var signed []string
	r := readTestController(t, map[string]*domain.Message{"msg": msg}, &signed)
	for _, tc := range []struct {
		name, tenant, user, msgID string
		status                    int
	}{
		{"no identity", "team", "", "msg", 401},
		{"other tenant", "other", "new-assignee", "msg", 404},
		{"old assignee no longer has visibility", "team", "original-agent", "msg", 404},
		{"new assignee can see old image", "team", "new-assignee", "msg", 200},
		{"no such message", "team", "new-assignee", "missing", 404},
	} {
		t.Run(tc.name, func(t *testing.T) {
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
	if len(signed) != 1 || signed[0] != key {
		t.Fatalf("signed %v; expected exactly the tenant's v2 key", signed)
	}
}

func TestChatAttachmentReadCoversInboundFilesAndAppliesLegacyRules(t *testing.T) {
	v2PDF := chatattachment.Prefix + "team/" + legacyUUID + "_report.pdf"
	inbound := "telegram/team/channel-1/msg-1/" + legacyUUID + ".jpg"
	widget := "widget/team/channel-1/1732950000000_1a2b3c4d_photo.png"
	tenantless := "chat/attachments/" + legacyUUID + "_photo.png"
	msg := &domain.Message{
		ID: "inbound", TenantID: "team", ConversationID: "conv",
		Direction: domain.DirectionInbound, SenderType: domain.SenderCustomer,
		Attachments: []domain.Attachment{
			{StorageKey: inbound, MimeType: "image/jpeg"},
			{ID: "pdf", StorageKey: v2PDF, MimeType: "application/pdf", FileName: "report.pdf"},
			{StorageKey: widget, MimeType: "image/png"},
			// Unverified tenantless key: a browser could have saved another workspace's object here.
			{StorageKey: tenantless, MimeType: "image/png"},
			{StorageKey: tenantless, MimeType: "image/png", LegacyVerified: true},
			// Tenant-bound legacy key of another workspace planted in this tenant's message.
			{StorageKey: "telegram/other/channel-1/msg-1/" + legacyUUID + ".jpg", MimeType: "image/jpeg"},
			{StorageKey: "knowledges/pdf/team/file.pdf", MimeType: "application/pdf"},
			{StorageKey: "email-raw/" + legacyUUID + ".eml", MimeType: "message/rfc822"},
			{FileURL: "https://cdn.example/no-key.png"},
		},
	}
	internal := &domain.Message{ID: "note", TenantID: "team", ConversationID: "conv", IsInternal: true,
		Direction: domain.DirectionInternal, Attachments: []domain.Attachment{{ID: "n", StorageKey: v2PDF}}}
	var signed []string
	r := readTestController(t, map[string]*domain.Message{"inbound": msg, "note": internal}, &signed)

	req := httptest.NewRequest(http.MethodGet, "/api/v1/messages/by-id/inbound/attachment-urls", nil)
	req.Header.Set("X-Tenant-Id", "team")
	req.Header.Set("X-User-Id", "new-assignee")
	res := httptest.NewRecorder()
	r.ServeHTTP(res, req)
	if res.Code != 200 {
		t.Fatalf("got %d: %s", res.Code, res.Body.String())
	}
	var body struct {
		Data []attachmentURL `json:"data"`
	}
	if err := json.Unmarshal(res.Body.Bytes(), &body); err != nil {
		t.Fatal(err)
	}
	var indexes []int
	for _, link := range body.Data {
		indexes = append(indexes, link.Index)
	}
	if want := []int{0, 1, 2, 4}; len(indexes) != len(want) ||
		indexes[0] != 0 || indexes[1] != 1 || indexes[2] != 2 || indexes[3] != 4 {
		t.Fatalf("signed attachment positions %v, want %v (signed %v)", indexes, want, signed)
	}
	if body.Data[1].ID != "pdf" || strings.Contains(res.Body.String(), "storage_key") {
		t.Fatalf("unexpected response: %s", res.Body.String())
	}

	// Agents who can see the conversation already see internal notes in the history.
	req = httptest.NewRequest(http.MethodGet, "/api/v1/messages/by-id/note/attachment-urls", nil)
	req.Header.Set("X-Tenant-Id", "team")
	req.Header.Set("X-User-Id", "new-assignee")
	res = httptest.NewRecorder()
	r.ServeHTTP(res, req)
	if res.Code != 200 || !strings.Contains(res.Body.String(), `"id":"n"`) {
		t.Fatalf("internal note: got %d %s", res.Code, res.Body.String())
	}
}

func TestChatAttachmentBatchReadOmitsInvisibleMessages(t *testing.T) {
	key := chatattachment.Prefix + "team/a.png"
	rows := map[string]*domain.Message{
		"a":     {ID: "a", TenantID: "team", ConversationID: "conv", Attachments: []domain.Attachment{{ID: "1", StorageKey: key}}},
		"b":     {ID: "b", TenantID: "team", ConversationID: "conv", Attachments: []domain.Attachment{{ID: "2", StorageKey: key}}},
		"other": {ID: "other", TenantID: "other", ConversationID: "conv", Attachments: []domain.Attachment{{ID: "3", StorageKey: chatattachment.Prefix + "other/a.png"}}},
		"hidden": {ID: "hidden", TenantID: "team", ConversationID: "secret",
			Attachments: []domain.Attachment{{ID: "4", StorageKey: key}}},
	}
	var signed []string
	r := readTestController(t, rows, &signed)
	post := func(body string) *httptest.ResponseRecorder {
		req := httptest.NewRequest(http.MethodPost, "/api/v1/messages/attachment-urls", strings.NewReader(body))
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-Tenant-Id", "team")
		req.Header.Set("X-User-Id", "new-assignee")
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)
		return res
	}
	res := post(`{"message_ids":["a","b","a","other","hidden","missing"]}`)
	var body struct {
		Data map[string][]attachmentURL `json:"data"`
	}
	if res.Code != 200 || json.Unmarshal(res.Body.Bytes(), &body) != nil {
		t.Fatalf("got %d: %s", res.Code, res.Body.String())
	}
	if len(body.Data) != 2 || len(body.Data["a"]) != 1 || len(body.Data["b"]) != 1 || len(signed) != 2 {
		t.Fatalf("unexpected batch result %s (signed %v)", res.Body.String(), signed)
	}

	ids := make([]string, maxBatchMessages+1)
	for i := range ids {
		ids[i] = `"a"`
	}
	if res := post(`{"message_ids":[` + strings.Join(ids, ",") + `]}`); res.Code != 400 {
		t.Fatalf("oversized batch: got %d", res.Code)
	}
	if res := post(`{"message_ids":[]}`); res.Code != 400 {
		t.Fatalf("empty batch: got %d", res.Code)
	}
}
