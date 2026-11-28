package realtime

import (
	"context"
	"errors"
	"testing"
)

func TestStaffEventUsesCurrentConversationVisibility(t *testing.T) {
	staff := newStaff(defaultTenants())
	staff.SetAuthUserID("user-1")
	allowed := true
	staff.hub.SetConversationVisibility(func(_ context.Context, tenant, user, id string) bool {
		return allowed && tenant == "tenant-1" && user == "user-1" && id == "own-conv"
	})
	event := []byte(`{"type":"message.created","scope":"conversation","scopeId":"own-conv"}`)
	if !staff.subscribeAllowed("conversation:own-conv") || !staff.staffEventAllowed(event) {
		t.Fatal("visible conversation must be available")
	}
	allowed = false
	if staff.staffEventAllowed(event) {
		t.Fatal("an already-open subscription must stop receiving after scope is narrowed")
	}
}

type stubConversationTenants struct {
	tenants map[string]string
	calls   int
}

func (s *stubConversationTenants) TenantOf(ctx context.Context, conversationID string) (string, error) {
	s.calls++
	tenant, ok := s.tenants[conversationID]
	if !ok {
		return "", errors.New("unknown conversation")
	}
	return tenant, nil
}

func newStaff(tenants ConversationTenants) *Client {
	hub := NewHub()
	hub.SetConversationTenants(tenants)
	staff := NewClient(hub, nil, "member-1", nil)
	staff.SetTenantID("tenant-1")
	return staff
}

func defaultTenants() *stubConversationTenants {
	return &stubConversationTenants{tenants: map[string]string{
		"own-conv":   "tenant-1",
		"other-conv": "tenant-2",
	}}
}

func TestStaffMaySubscribeToTheirOwnWorkspaceOnly(t *testing.T) {
	staff := newStaff(defaultTenants())

	if !staff.subscribeAllowed("workspace:tenant-1:conversations") {
		t.Fatal("staff must receive their own workspace")
	}
	if staff.subscribeAllowed("workspace:tenant-2:conversations") {
		t.Fatal("staff must not receive another workspace")
	}
}

func TestStaffMaySubscribeToTheirOwnMentionsOnly(t *testing.T) {
	staff := newStaff(defaultTenants())

	if !staff.subscribeAllowed("mentions:member-1") {
		t.Fatal("staff must receive their own mentions")
	}
	if staff.subscribeAllowed("mentions:member-2") {
		t.Fatal("staff must not read someone else's mentions")
	}
}

func TestStaffMaySubscribeToConversationsOfTheirWorkspaceOnly(t *testing.T) {
	staff := newStaff(defaultTenants())

	if !staff.subscribeAllowed("conversation:own-conv") {
		t.Fatal("staff must be able to open a conversation of their workspace")
	}
	if staff.subscribeAllowed("conversation:other-conv") {
		t.Fatal("staff must not open a conversation of another workspace")
	}
}

func TestConversationLookupFailureIsRejected(t *testing.T) {
	staff := newStaff(defaultTenants())

	if staff.subscribeAllowed("conversation:unknown") {
		t.Fatal("a conversation whose workspace cannot be resolved must be rejected")
	}
}

func TestGlobalAndUnknownTopicsAreRejectedForStaff(t *testing.T) {
	staff := newStaff(defaultTenants())

	for _, topic := range []string{"conversations", "workspace:tenant-1", "conversation:", "conversation:a:b", "anything"} {
		if staff.subscribeAllowed(topic) {
			t.Fatalf("staff must not be allowed topic %q", topic)
		}
	}
}

func TestStaffWithoutVerifiedWorkspaceGetsNothing(t *testing.T) {
	hub := NewHub()
	hub.SetConversationTenants(defaultTenants())
	staff := NewClient(hub, nil, "member-1", nil)

	for _, topic := range []string{"workspace:tenant-1:conversations", "mentions:member-1", "conversation:own-conv"} {
		if staff.subscribeAllowed(topic) {
			t.Fatalf("a client without a verified workspace must not get topic %q", topic)
		}
	}
}

func TestStaffTypingOnlyIntoSubscribedTopics(t *testing.T) {
	staff := newStaff(defaultTenants())

	if staff.typingAllowed("conversation:own-conv") {
		t.Fatal("staff must not type into a conversation they have not subscribed to")
	}
	staff.hub.addClient("conversation:own-conv", staff)
	if !staff.typingAllowed("conversation:own-conv") {
		t.Fatal("staff must be able to type into a subscribed conversation")
	}
	if staff.typingAllowed("conversation:other-conv") {
		t.Fatal("staff must not type into another conversation")
	}
}
