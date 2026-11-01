package service

import (
	"context"
	"errors"
	"strings"
	"testing"
)

type recordedBroadcast struct {
	topic     string
	staffOnly bool
}

type recordingBroadcaster struct {
	sent []recordedBroadcast
}

func (r *recordingBroadcaster) Broadcast(topic string, payload any) {
	r.sent = append(r.sent, recordedBroadcast{topic: topic})
}

func (r *recordingBroadcaster) BroadcastStaffOnly(topic string, payload any) {
	r.sent = append(r.sent, recordedBroadcast{topic: topic, staffOnly: true})
}

func (r *recordingBroadcaster) topics() map[string]bool {
	result := make(map[string]bool)
	for _, sent := range r.sent {
		result[sent.topic] = true
	}
	return result
}

type stubTenants struct {
	tenant string
	err    error
}

func (s stubTenants) TenantOf(ctx context.Context, conversationID string) (string, error) {
	return s.tenant, s.err
}

func broadcastMessage(svc *RealtimeService, internal bool) {
	svc.BroadcastMessageCreated("m1", "", "c1", "hello", "", "AGENT", "agent-1", "", "TEXT", "OUTBOUND",
		nil, nil, nil, internal, nil)
}

func TestNewMessageReachesTheConversationsWorkspace(t *testing.T) {
	hub := &recordingBroadcaster{}
	broadcastMessage(NewRealtimeService(hub, stubTenants{tenant: "tenant-1"}), false)

	topics := hub.topics()
	if !topics["workspace:tenant-1:conversations"] {
		t.Fatalf("expected the workspace topic, got %v", hub.sent)
	}
	if !topics["conversation:c1"] {
		t.Fatalf("expected the conversation topic, got %v", hub.sent)
	}
}

func TestNoEventIsSentToTheGlobalConversationsTopic(t *testing.T) {
	hub := &recordingBroadcaster{}
	svc := NewRealtimeService(hub, stubTenants{tenant: "tenant-1"})

	broadcastMessage(svc, false)
	broadcastMessage(svc, true)
	svc.BroadcastConversationUpdated("c1", "tenant-1", map[string]any{"status": "RESOLVED"})

	if hub.topics()["conversations"] {
		t.Fatal("the global conversations topic leaks every workspace and must not be used")
	}
	if !hub.topics()["workspace:tenant-1:conversations"] {
		t.Fatal("updates must still reach the workspace topic")
	}
}

func TestInternalNoteToTheWorkspaceStaysStaffOnly(t *testing.T) {
	hub := &recordingBroadcaster{}
	broadcastMessage(NewRealtimeService(hub, stubTenants{tenant: "tenant-1"}), true)

	for _, sent := range hub.sent {
		if sent.topic == "workspace:tenant-1:conversations" && !sent.staffOnly {
			t.Fatal("an internal note must be broadcast to the workspace as staff-only")
		}
	}
}

func TestUnresolvedTenantSkipsTheWorkspaceTopic(t *testing.T) {
	hub := &recordingBroadcaster{}
	broadcastMessage(NewRealtimeService(hub, stubTenants{err: errors.New("down")}), false)

	for topic := range hub.topics() {
		if strings.HasPrefix(topic, "workspace:") {
			t.Fatalf("no workspace topic may be used when the tenant is unknown, got %s", topic)
		}
	}
	if !hub.topics()["conversation:c1"] {
		t.Fatal("the conversation topic must still receive the message")
	}
}
