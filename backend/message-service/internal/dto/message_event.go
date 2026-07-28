package dto

import "time"

type MessageCreateEvent struct {
	ConversationID string    `json:"conversationId"`
	Content        string    `json:"content"`
	SenderType     string    `json:"senderType"`
	SentAt         time.Time `json:"sentAt"`
}
