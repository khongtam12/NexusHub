package dto

import (
	"time"

	"iuh.fit/message-service/internal/domain"
)

type MessageCreateEvent struct {
	MessageID         string        `json:"messageId"`
	ConversationID    string        `json:"conversationId"`
	TenantID          string        `json:"tenantId"`
	SenderID          string        `json:"senderId"`
	Content           string        `json:"content"`
	SenderType        string        `json:"senderType"`
	SentAt            time.Time     `json:"sentAt"`
	Reply             *domain.Reply `json:"reply,omitempty"`
	IsInternal        bool          `json:"isInternal"`
	MentionedAgentIDs []string      `json:"mentionedAgentIds,omitempty"`
	ID                string        `json:"id"`
	MessageType       string        `json:"messageType,omitempty"`
	AttachmentCount int `json:"attachmentCount,omitempty"`
}
