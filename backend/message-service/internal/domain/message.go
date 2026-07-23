package domain

import "time"

type Message struct {
	ID               string                 `json:"id" bson:"_id"`
	Direction        MessageDirection       `json:"direction" bson:"direction"`
	ConversationID   string                 `json:"conversation_id" bson:"conversation_id"`
	SenderType       SenderType             `json:"sender_type" bson:"sender_type"`
	SenderID         string                 `json:"sender_id" bson:"sender_id"`
	MessageType      MessageType            `json:"message_type" bson:"message_type"`
	Content          string                 `json:"content" bson:"content"`
	Payload          map[string]interface{} `json:"payload" bson:"payload"`
	ChannelMessageID string                 `json:"channel_message_id" bson:"channel_message_id"`
	Attachments      []Attachment           `json:"attachments" bson:"attachments"`
	DeliveryStatus   DeliveryStatus         `json:"delivery_status" bson:"delivery_status"`
	SentAt           time.Time              `json:"sent_at" bson:"sent_at"`
	CreatedAt        time.Time              `json:"created_at" bson:"created_at"`
	UpdatedAt        time.Time              `json:"updated_at" bson:"updated_at"`
}
