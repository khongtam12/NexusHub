package service

import (
	"time"

	"iuh.fit/message-service/internal/dto"
	"iuh.fit/message-service/internal/realtime"
)

type RealtimeService struct {
	hub *realtime.Hub
}

func NewRealtimeService(hub *realtime.Hub) *RealtimeService {
	return &RealtimeService{hub: hub}
}

func (s *RealtimeService) BroadcastMessageCreated(msgID, conversationID, workspaceID, content, senderType string) {
	event := dto.RealtimeEvent{
		Type:        "message.created",
		Scope:       "conversation",
		ScopeID:     conversationID,
		WorkspaceID: workspaceID,
		Timestamp:   time.Now(),
		Data: map[string]any{
			"messageId":      msgID,
			"content":        content,
			"senderType":     senderType,
			"conversationId": conversationID,
		},
	}

	s.hub.Broadcast("conversation:"+conversationID, event)
	if workspaceID != "" {
		s.hub.Broadcast("workspace:"+workspaceID+":conversations", event)
	}
}

func (s *RealtimeService) BroadcastConversationUpdated(conversationID, workspaceID string, data map[string]any) {
	event := dto.RealtimeEvent{
		Type:        "conversation.updated",
		Scope:       "conversation",
		ScopeID:     conversationID,
		WorkspaceID: workspaceID,
		Timestamp:   time.Now(),
		Data:        data,
	}

	s.hub.Broadcast("conversation:"+conversationID, event)
	if workspaceID != "" {
		s.hub.Broadcast("workspace:"+workspaceID+":conversations", event)
	}
}
