package dto

import "iuh.fit/message-service/internal/domain"

type SendMessageRequest struct {
	ConversationID   string                 `json:"conversation_id" binding:"required"`
	Direction        domain.MessageDirection `json:"direction" binding:"required"`
	SenderType       domain.SenderType       `json:"sender_type" binding:"required"`
	SenderID         string                 `json:"sender_id" binding:"required"`
	MessageType      domain.MessageType      `json:"message_type" binding:"required"`
	Content          string                 `json:"content"`
	Payload          map[string]interface{} `json:"payload"`
	ChannelMessageID string                 `json:"channel_message_id"`
	Attachments      []domain.Attachment    `json:"attachments"`
}

type UpdateStatusRequest struct {
	Status domain.DeliveryStatus `json:"status" binding:"required"`
}

func (r *SendMessageRequest) ToDomain() *domain.Message {
	return &domain.Message{
		ConversationID:   r.ConversationID,
		Direction:        r.Direction,
		SenderType:       r.SenderType,
		SenderID:         r.SenderID,
		MessageType:      r.MessageType,
		Content:          r.Content,
		Payload:          r.Payload,
		ChannelMessageID: r.ChannelMessageID,
		Attachments:      r.Attachments,
	}
}
