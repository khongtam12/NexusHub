package domain

import "time"

type Reaction struct {
	Emoji      string    `json:"emoji" bson:"emoji"`
	UserID     string    `json:"user_id" bson:"user_id"`
	UserName   string    `json:"user_name,omitempty" bson:"user_name,omitempty"`
	UserAvatar string    `json:"user_avatar,omitempty" bson:"user_avatar,omitempty"`
	CreatedAt  time.Time `json:"created_at" bson:"created_at"`
}

type Reply struct {
	OriginalMessageID string       `json:"original_message_id" bson:"original_message_id"`
	SenderID          string       `json:"sender_id" bson:"sender_id"`
	SenderName        string       `json:"sender_name,omitempty" bson:"sender_name,omitempty"`
	MessageType       string       `json:"message_type" bson:"message_type"`
	Content           string       `json:"content" bson:"content"`
	Attachments       []Attachment `json:"attachments" bson:"attachments"`
}

type Message struct {
	ID                    string                 `json:"id" bson:"_id,omitempty"`
	ConversationID        string                 `json:"conversation_id" bson:"conversation_id"`
	TenantID              string                 `json:"tenant_id" bson:"tenant_id"`
	Direction             MessageDirection       `json:"direction" bson:"direction"`
	SenderType            SenderType             `json:"sender_type" bson:"sender_type"`
	SenderID              string                 `json:"sender_id" bson:"sender_id"`
	SenderName            string                 `json:"sender_name,omitempty" bson:"sender_name,omitempty"`
	MessageType           MessageType            `json:"message_type" bson:"message_type"`
	Content               string                 `json:"content" bson:"content"`
	ContentHTML           string                 `json:"content_html" bson:"content_html"`
	RawEmailStorageKey    string                 `json:"raw_email_storage_key" bson:"raw_email_storage_key"`
	RawEmailURL           string                 `json:"raw_email_url" bson:"raw_email_url"`
	Reply                 Reply                  `json:"reply,omitempty" bson:"reply,omitempty"`
	Reactions             []Reaction             `json:"reactions,omitempty" bson:"reactions,omitempty"`
	Payload               map[string]interface{} `json:"payload" bson:"payload"`
	ChannelMessageID      string                 `json:"channel_message_id" bson:"channel_message_id"`
	ChannelMessageAliases []string               `json:"-" bson:"channel_message_aliases,omitempty"`
	Attachments           []Attachment           `json:"attachments" bson:"attachments"`
	DeliveryStatus        DeliveryStatus         `json:"delivery_status" bson:"delivery_status"`
	SentAt                time.Time              `json:"sent_at" bson:"sent_at"`
	CreatedAt             time.Time              `json:"created_at" bson:"created_at"`
	UpdatedAt             time.Time              `json:"updated_at" bson:"updated_at"`
	IsInternal            bool                   `json:"is_internal" bson:"is_internal"`
	MentionedAgentIDs     []string               `json:"mentioned_agent_ids,omitempty" bson:"mentioned_agent_ids,omitempty"`

	EventPublishedAt *time.Time `json:"-" bson:"event_published_at,omitempty"`
}
