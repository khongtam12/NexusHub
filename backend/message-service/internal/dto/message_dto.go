package dto

import (
	"time"

	"iuh.fit/message-service/internal/domain"
)

type SendMessageRequest struct {
	ConversationID         string                  `json:"conversation_id" binding:"required"`
	TenantID               string                  `json:"tenant_id"`
	Direction              domain.MessageDirection `json:"direction" binding:"required"`
	SenderType             domain.SenderType       `json:"sender_type" binding:"required"`
	SenderID               string                  `json:"sender_id" binding:"required"`
	SenderName             string                  `json:"sender_name"`
	MessageType            domain.MessageType      `json:"message_type" binding:"required"`
	Content                string                  `json:"content"`
	Payload                map[string]interface{}  `json:"payload"`
	ChannelMessageID       string                  `json:"channel_message_id"`
	SentAt                 time.Time               `json:"sent_at"`
	Attachments            []domain.Attachment     `json:"attachments"`
	AttachmentUploadTokens []string                `json:"attachment_upload_tokens"`
	Reply                  *domain.Reply           `json:"reply,omitempty"`
	IsInternal             bool                    `json:"is_internal"`
	MentionedAgentIDs      []string                `json:"mentioned_agent_ids,omitempty"`
}

type UpdateStatusRequest struct {
	Status domain.DeliveryStatus `json:"status" binding:"required"`
}

func (r *SendMessageRequest) ToDomain() *domain.Message {
	msg := &domain.Message{
		ConversationID:    r.ConversationID,
		TenantID:          r.TenantID,
		Direction:         r.Direction,
		SenderType:        r.SenderType,
		SenderID:          r.SenderID,
		SenderName:        r.SenderName,
		MessageType:       r.MessageType,
		Content:           r.Content,
		Payload:           r.Payload,
		ChannelMessageID:  r.ChannelMessageID,
		SentAt:            r.SentAt,
		Attachments:       r.Attachments,
		IsInternal:        r.IsInternal || r.Direction == "INTERNAL",
		MentionedAgentIDs: r.MentionedAgentIDs,
	}
	if r.Reply != nil {
		msg.Reply = *r.Reply
	}
	return msg
}
