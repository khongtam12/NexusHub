package dto

import (
	"time"

	"iuh.fit/message-service/internal/domain"
)

type MessageCreateEvent struct {
	ID             string        `json:"id"`
	ConversationID string        `json:"conversationId"`
	SenderID       string        `json:"senderId"`
	Content        string        `json:"content"`
	SenderType     string        `json:"senderType"`
	SentAt         time.Time     `json:"sentAt"`
	Reply          *domain.Reply `json:"reply,omitempty"`
}
