package dto

import (
	"time"

	"iuh.fit/message-service/internal/domain"
)

type MessageCreateEvent struct {
	ConversationID string        `json:"conversationId"`
	Content        string        `json:"content"`
	SenderType     string        `json:"senderType"`
	SentAt         time.Time     `json:"sentAt"`
	Reply          *domain.Reply `json:"reply,omitempty"`
}
