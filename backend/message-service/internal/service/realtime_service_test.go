package service

import (
	"context"
	"errors"
	"strings"
	"testing"

	"iuh.fit/message-service/internal/dto"
)

type recordedBroadcast struct {
	topic     string
	staffOnly bool
	payload   any
}

type recordingBroadcaster struct {
	sent []recordedBroadcast
}

func (r *recordingBroadcaster) Broadcast(topic string, payload any) {
	r.sent = append(r.sent, recordedBroadcast{topic: topic, payload: payload})
}

func (r *recordingBroadcaster) BroadcastStaffOnly(topic string, payload any) {
	r.sent = append(r.sent, recordedBroadcast{topic: topic, staffOnly: true, payload: payload})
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

func TestConversationAIAvailabilityDoesNotExposeStaffDetails(t *testing.T) {
	for _, tc := range []struct {
		name, event, status, assignee string
		wantEvent, botHandling        bool
	}{
		{"takeover", "assignee.changed", "AGENT_HANDLED", "agent-1", true, false},
		{"team transfer", "conversation.inbox_changed", "AGENT_HANDLED", "agent-1", true, false},
		{"handoff", "status.changed", "PENDING_AGENT", "", true, false},
		{"return to bot", "status.changed", "BOT_HANDLED", "", true, true},
		{"already assigned", "assignee.changed", "BOT_HANDLED", "agent-1", true, false},
		{"unrelated update", "priority.changed", "BOT_HANDLED", "", false, false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			hub := &recordingBroadcaster{}
			svc := NewRealtimeService(hub, stubTenants{tenant: "tenant-1"})
			svc.BroadcastConversationUpdated("c1", "tenant-1", map[string]any{
				"eventName": tc.event, "status": tc.status, "assignedAgentId": tc.assignee,
			})
			wantCount := 2
			if tc.wantEvent {
				wantCount++
			}
			if len(hub.sent) != wantCount || !hub.sent[0].staffOnly || !hub.sent[1].staffOnly {
				t.Fatalf("unexpected broadcasts: %+v", hub.sent)
			}
			if !tc.wantEvent {
				return
			}
			public := hub.sent[2]
			event, ok := public.payload.(dto.RealtimeEvent)
			if !ok || public.staffOnly || public.topic != "conversation:c1" ||
				event.Type != "conversation.ai_availability" || event.ScopeID != "c1" ||
				event.WorkspaceID != "" || len(event.Data) != 1 || event.Data["botHandling"] != tc.botHandling {
				t.Fatalf("unexpected public availability: %+v", public)
			}
		})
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
