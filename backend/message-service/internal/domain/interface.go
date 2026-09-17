package domain

import (
	"context"
	"time"
)

// MessagePage là response của API phân trang tin nhắn dạng Cursor
type MessagePage struct {
	Data       []*Message `json:"data"`
	Limit      int        `json:"limit"`
	HasMore    bool       `json:"has_more"`
	NextCursor string     `json:"next_cursor,omitempty"`
}

type MessageRepository interface {
	Create(ctx context.Context, msg *Message) error
	FindByChannelMessageID(ctx context.Context, tenantID string, channelMessageID string) (*Message, error)
	GetByConversationID(ctx context.Context, conversationID string, limit int, beforeID string, excludeInternal bool) ([]*Message, bool, error)
	UpdateStatus(ctx context.Context, messageId string, status DeliveryStatus) (string, error)
	ToggleReaction(ctx context.Context, messageID string, reaction Reaction) ([]Reaction, string, error)

	MarkEventPublished(ctx context.Context, messageID string) error

	FindUnpublishedEvents(ctx context.Context, createdBefore time.Time, limit int) ([]*Message, error)

	MarkExistingEventsPublishedOnce(ctx context.Context) (int64, error)

	EnsureOutboxIndex(ctx context.Context) error
}

type MessageService interface {
	SendMessage(ctx context.Context, msg *Message) (*Message, error)
	GetConversationMessages(ctx context.Context, conversationID string, limit int, beforeID string) (*MessagePage, error)
	GetConversationMessagesByContact(ctx context.Context, conversationID string, limit int, beforeID string) (*MessagePage, error)

	UpdateStatus(ctx context.Context, messageId string, status DeliveryStatus) error
	ToggleReaction(ctx context.Context, messageID string, reaction Reaction) ([]Reaction, string, error)
}
