package dto

import (
	"time"

	"iuh.fit/message-service/internal/domain"
)

type MessageCreateEvent struct {
	MessageID         string              `json:"messageId"`
	ConversationID    string              `json:"conversationId"`
	TenantID          string              `json:"tenantId"`
	SenderID          string              `json:"senderId"`
	Subject           string              `json:"subject,omitempty"`
	Content           string              `json:"content"`
	ContentHTML       string              `json:"contentHtml,omitempty"`
	SenderType        string              `json:"senderType"`
	MessageType       string              `json:"messageType,omitempty"`
	Direction         string              `json:"direction,omitempty"`
	SentAt            time.Time           `json:"sentAt"`
	Reply             *domain.Reply       `json:"reply,omitempty"`
	Attachments       []domain.Attachment `json:"attachments,omitempty"`
	Payload           map[string]interface{} `json:"payload,omitempty"`
	IsInternal        bool                `json:"isInternal"`
	MentionedAgentIDs []string            `json:"mentionedAgentIds,omitempty"`
	ID                string              `json:"id"`
	AttachmentCount   int                 `json:"attachmentCount,omitempty"`
}

type MessageReactionChangedEvent struct {
	Type           string            `json:"type"`
	MessageID      string            `json:"messageId"`
	ConversationID string            `json:"conversationId"`
	TenantID       string            `json:"tenantId"`
	UserID         string            `json:"userId"`
	UserName       string            `json:"userName,omitempty"`
	UserAvatar     string            `json:"userAvatar,omitempty"`
	SenderType     string            `json:"senderType"`
	Emoji          string            `json:"emoji"`
	Action         string            `json:"action"`
	Reactions      []domain.Reaction `json:"reactions,omitempty"`
}
