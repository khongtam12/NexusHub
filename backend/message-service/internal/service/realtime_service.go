package service

import (
	"context"
	"log"
	"time"

	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
)

type TenantResolver interface {
	TenantOf(ctx context.Context, conversationID string) (string, error)
}

type Broadcaster interface {
	Broadcast(topic string, payload any)
	BroadcastStaffOnly(topic string, payload any)
}

type RealtimeService struct {
	hub     Broadcaster
	tenants TenantResolver
}

func NewRealtimeService(hub Broadcaster, tenants TenantResolver) *RealtimeService {
	return &RealtimeService{hub: hub, tenants: tenants}
}

func (s *RealtimeService) conversationTenant(conversationID string) string {
	if s.tenants == nil {
		return ""
	}
	tenantID, err := s.tenants.TenantOf(context.Background(), conversationID)
	if err != nil {
		log.Printf("could not resolve the workspace of conversation %s: %v", conversationID, err)
		return ""
	}
	return tenantID
}

func (s *RealtimeService) BroadcastMessageCreated(msgID, channelMessageID, conversationID, content, contentHTML, senderType, senderID, subject, messageType string, direction string, reply *domain.Reply, attachments []domain.Attachment, payload map[string]interface{}, isInternal bool, mentionedAgentIDs []string) {
	workspaceID := s.conversationTenant(conversationID)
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

	topic := "conversation:" + conversationID
	s.hub.BroadcastStaffOnly(topic, event)
	if workspaceID != "" {
		s.hub.BroadcastStaffOnly("workspace:"+workspaceID+":conversations", event)
	}

	// Guests share the conversation room, but only need to know if Fin can handle it.
	switch data["eventName"] {
	case "assignee.changed", "status.changed", "conversation.inbox_changed":
		status, _ := data["status"].(string)
		switch status {
		case "BOT_HANDLED", "AGENT_HANDLED", "PENDING_AGENT", "RESOLVED", "SPAM":
			assignee, _ := data["assignedAgentId"].(string)
			s.hub.Broadcast(topic, dto.RealtimeEvent{
				Type:      "conversation.ai_availability",
				Scope:     "conversation",
				ScopeID:   conversationID,
				Timestamp: event.Timestamp,
				Data:      map[string]any{"botHandling": status == "BOT_HANDLED" && assignee == ""},
			})
		}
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
