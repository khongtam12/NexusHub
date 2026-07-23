package domain

import "context"

type MessageRepository interface {
	Create(ctx context.Context, msg *Message) error
	GetByConversationID(ctx context.Context, conversationID string, limit int, page int) ([]*Message, error)
	UpdateStatus(ctx context.Context, messageId string, status DeliveryStatus) error
}

type MessageService interface {
	SendMessage(ctx context.Context, msg *Message) (*Message, error)
	GetConversationMessages(ctx context.Context, conversationID string, limit int, page int) ([]*Message, error)
	UpdateStatus(ctx context.Context, messageId string, status DeliveryStatus) error
}
