package service

import (
	"time"

	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	"iuh.fit/message-service/internal/realtime"
)

type RealtimeService struct {
	hub *realtime.Hub
}

func NewRealtimeService(hub *realtime.Hub) *RealtimeService {
	return &RealtimeService{hub: hub}
}

func (s *RealtimeService) BroadcastMessageCreated(msgID, conversationID, workspaceID, content, senderType, senderID, messageType string, reply *domain.Reply, attachments []domain.Attachment) {
	event := dto.RealtimeEvent{
		Type:        "message.created",
		Scope:       "conversation",
		ScopeID:     conversationID,
		WorkspaceID: workspaceID,
		Timestamp:   time.Now(),
		Data: map[string]any{
			"messageId":       msgID,
			"id":              msgID,
			"content":         content,
			"senderType":      senderType,
			"sender_type":     senderType,
			"senderId":        senderID,
			"sender_id":       senderID,
			"conversationId":  conversationID,
			"conversation_id": conversationID,
			"messageType":     messageType,
			"message_type":    messageType,
			"reply":           reply,
			"attachments":     attachments,
		},
	}

	s.hub.Broadcast("conversation:"+conversationID, event)
	s.hub.Broadcast("conversations", event)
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
	s.hub.Broadcast("conversations", event)

	if workspaceID != "" {
		s.hub.Broadcast("workspace:"+workspaceID+":conversations", event)
	}
}
func (s *RealtimeService) BroadcastReactionUpdated(msgID, conversationID string, reactions []domain.Reaction) {
	event := dto.RealtimeEvent{
		Type:    "message.reaction_updated",
		Scope:   "conversation",
		ScopeID: conversationID,
		Data: map[string]any{
			"messageId":      msgID,
			"conversationId": conversationID,
			"reactions":      reactions,
		},
	}
	s.hub.Broadcast("conversation:"+conversationID, event)
}
