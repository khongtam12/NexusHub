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
	FindByID(ctx context.Context, messageID string) (*Message, error)
	FindByChannelMessageID(ctx context.Context, tenantID string, channelMessageID string) (*Message, error)
	FindProviderReplyTarget(ctx context.Context, tenantID, conversationID, mid string) (*Message, error)
	FindInstagramReactionTarget(ctx context.Context, tenantID, mid string) (*Message, error)
	RememberPrivatePart(ctx context.Context, messageID, tenantID, conversationID, mid string) (bool, error)
	GetByConversationID(ctx context.Context, conversationID string, limit int, beforeID string, excludeInternal bool) ([]*Message, bool, error)
	UpdateChannelMessageID(ctx context.Context, messageID string, channelMessageID string) error
	UpdateStatus(ctx context.Context, messageId string, status DeliveryStatus) (string, error)
	ToggleReaction(ctx context.Context, messageID string, reaction Reaction) ([]Reaction, string, error)
	SetReaction(ctx context.Context, messageID string, reaction Reaction, remove bool) ([]Reaction, string, error)

	MarkEventPublished(ctx context.Context, messageID string) error

	FindUnpublishedEvents(ctx context.Context, createdBefore time.Time, limit int) ([]*Message, error)

	MarkExistingEventsPublishedOnce(ctx context.Context) (int64, error)

	EnsureOutboxIndex(ctx context.Context) error
	EnsureMessageQueryIndexes(ctx context.Context) error
}

type MessageService interface {
	SendMessage(ctx context.Context, msg *Message) (*Message, error)
	FindByID(ctx context.Context, messageID string) (*Message, error)
	FindByChannelMessageID(ctx context.Context, tenantID string, channelMessageID string) (*Message, error)
	FindProviderReplyTarget(ctx context.Context, tenantID, conversationID, mid string) (*Message, error)
	FindInstagramReactionTarget(ctx context.Context, tenantID, mid string) (*Message, error)
	RememberPrivatePart(ctx context.Context, messageID, tenantID, conversationID, mid string) (bool, error)
	GetConversationMessages(ctx context.Context, conversationID string, limit int, beforeID string) (*MessagePage, error)
	GetConversationMessagesByContact(ctx context.Context, conversationID string, limit int, beforeID string) (*MessagePage, error)

	UpdateChannelMessageID(ctx context.Context, messageID string, channelMessageID string) error
	UpdateStatus(ctx context.Context, messageId string, status DeliveryStatus) error
	ToggleReaction(ctx context.Context, messageID string, reaction Reaction, senderType string, source string) ([]Reaction, string, error)
	SetReaction(ctx context.Context, messageID string, reaction Reaction, remove bool, senderType string, source string) ([]Reaction, string, error)
}
