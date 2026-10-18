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

func (s *RealtimeService) BroadcastMessageCreated(msgID, channelMessageID, conversationID, workspaceID, content, contentHTML, senderType, senderID, subject, messageType string, direction string, reply *domain.Reply, attachments []domain.Attachment, payload map[string]interface{}, isInternal bool, mentionedAgentIDs []string) {
	event := dto.RealtimeEvent{
		Type:        "message.created",
		Scope:       "conversation",
		ScopeID:     conversationID,
		WorkspaceID: workspaceID,
		Timestamp:   time.Now().UTC(),
		Data: map[string]any{
			"messageId":          msgID,
			"id":                 msgID,
			"channelMessageId":   channelMessageID,
			"channel_message_id": channelMessageID,
			"content":            content,
			"subject":            subject,
			"contentHtml":        contentHTML,
			"content_html":       contentHTML,
			"senderType":         senderType,
			"sender_type":        senderType,
			"senderId":           senderID,
			"sender_id":          senderID,
			"conversationId":     conversationID,
			"conversation_id":    conversationID,
			"messageType":        messageType,
			"message_type":       messageType,
			"direction":          direction,
			"reply":              reply,
			"attachments":        attachments,
			"payload":            payload,
			"isInternal":         isInternal,
			"is_internal":        isInternal,
			"mentionedAgentIds":  mentionedAgentIDs,
		},
	}

	broadcast := s.hub.Broadcast
	if isInternal {
		broadcast = s.hub.BroadcastStaffOnly
	}

	broadcast("conversation:"+conversationID, event)
	broadcast("conversations", event)
	// Nếu là ghi chú nội bộ có @mention, phát thêm kênh mentions cho từng agent được tag
	if isInternal && len(mentionedAgentIDs) > 0 {
		for _, agentID := range mentionedAgentIDs {
			if agentID == "" {
				continue
			}
			s.hub.Broadcast("mentions:"+agentID, dto.RealtimeEvent{
				Type:      "mention.created",
				Scope:     "agent",
				ScopeID:   agentID,
				Timestamp: event.Timestamp,
				Data: map[string]any{
					"conversationId":   conversationID,
					"messageId":        msgID,
					"mentionedByAgent": senderID,
					"content":          content,
				},
			})
		}
	}

	if workspaceID != "" {
		broadcast("workspace:"+workspaceID+":conversations", event)
	}
}

func (s *RealtimeService) BroadcastConversationUpdated(conversationID, workspaceID string, data map[string]any) {
	event := dto.RealtimeEvent{
		Type:        "conversation.updated",
		Scope:       "conversation",
		ScopeID:     conversationID,
		WorkspaceID: workspaceID,
		Timestamp:   time.Now().UTC(),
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

func (s *RealtimeService) BroadcastMessageStatusUpdated(msgID, conversationID, status string) {
	event := dto.RealtimeEvent{
		Type:      "message.status_updated",
		Scope:     "conversation",
		ScopeID:   conversationID,
		Timestamp: time.Now(),
		Data: map[string]any{
			"messageId":      msgID,
			"conversationId": conversationID,
			"status":         status,
		},
	}
	s.hub.Broadcast("conversation:"+conversationID, event)
}

func (s *RealtimeService) BroadcastAIProcessEvent(conversationID string, payload map[string]any) {
	event := dto.RealtimeEvent{
		Type:      "ai.process",
		Scope:     "conversation",
		ScopeID:   conversationID,
		Timestamp: time.Now().UTC(),
		Data:      payload,
	}
	s.hub.Broadcast("conversation:"+conversationID, event)
}
