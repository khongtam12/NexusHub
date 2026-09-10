package consumer

import (
	"context"
	"encoding/json"
	"log"
	"time"

	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

const EmailSaveQueueName = "message:email-save-topic"

type EmailConsumer struct {
	messageService domain.MessageService
}

func NewEmailConsumer(msgSvc domain.MessageService) *EmailConsumer {
	return &EmailConsumer{
		messageService: msgSvc,
	}
}

func (c *EmailConsumer) StartConsuming(ctx context.Context) {
	if rabbitPkg.Client == nil || rabbitPkg.Client.Channel == nil {
		log.Printf("[EmailConsumer] RabbitMQ Client or Channel is nil. Cannot start consuming.")
		return
	}

	ch := rabbitPkg.Client.Channel

	// 1. Ensure Queue exists on RabbitMQ
	q, err := ch.QueueDeclare(
		EmailSaveQueueName, // name
		true,               // durable
		false,              // delete when unused
		false,              // exclusive
		false,              // no-wait
		nil,                // arguments
	)
	if err != nil {
		log.Printf("[EmailConsumer] Failed to declare queue %s: %v", EmailSaveQueueName, err)
		return
	}

	// 2. Consume messages from queue
	msgs, err := ch.Consume(
		q.Name, // queue
		"",     // consumer tag
		false,  // auto-ack (false = manual ack)
		false,  // exclusive
		false,  // no-local
		false,  // no-wait
		nil,    // args
	)
	if err != nil {
		log.Printf("[EmailConsumer] Failed to register consumer on queue %s: %v", EmailSaveQueueName, err)
		return
	}

	log.Printf("[EmailConsumer] Started consuming queue: %s", EmailSaveQueueName)

	for {
		select {
		case <-ctx.Done():
			log.Printf("[EmailConsumer] Stopping consumer for queue %s...", EmailSaveQueueName)
			return
		case d, ok := <-msgs:
			if !ok {
				log.Printf("[EmailConsumer] Channel closed for queue %s", EmailSaveQueueName)
				return
			}

			c.handleMessage(d.Body)
			_ = d.Ack(false) // Confirm message processed successfully
		}
	}
}

func (c *EmailConsumer) handleMessage(body []byte) {
	var payload dto.SaveEmailMessagePayload
	if err := json.Unmarshal(body, &payload); err != nil {
		log.Printf("[EmailConsumer] Error unmarshaling email payload: %v. Raw body: %s", err, string(body))
		return
	}
	msgType := payload.MessageType
	if msgType == "" {
		msgType = string(domain.MessageTypeEmail)
	}
	attachments := mapAttachments(payload.Attachments)
	receivedAt := payload.ReceivedAt
	if receivedAt.IsZero() {
		receivedAt = time.Now().UTC()
	}

	msg := &domain.Message{
		ConversationID:     payload.ConversationID,
		TenantID:           payload.TenantID,
		Direction:          domain.MessageDirection(payload.Direction),
		SenderType:         domain.SenderType(payload.SenderType),
		SenderID:           payload.SenderID,
		SenderName:         payload.SenderName,
		MessageType:        domain.MessageType(payload.MessageType),
		Content:            payload.Content,
		ContentHTML:        payload.ContentHTML,
		RawEmailStorageKey: payload.RawEmailStorageKey,
		RawEmailURL:        payload.RawEmailURL,
		ChannelMessageID:   payload.ChannelMessageID,
		Payload:            payload.Payload,
		Attachments:        attachments,
		DeliveryStatus:     domain.DeliveryStatusDelivered,
		SentAt:             receivedAt,
		CreatedAt:          time.Now().UTC(),
		UpdatedAt:          time.Now().UTC(),
	}

	savedMsg, err := c.messageService.SendMessage(context.Background(), msg)
	if err != nil {
		log.Printf("[EmailConsumer] Failed to save email message to Mongo: %v", err)
		return
	}

	log.Printf("[EmailConsumer] Successfully saved email message ID=%s for conversationID=%s", savedMsg.ID, savedMsg.ConversationID)
}
func mapAttachments(src []dto.EmailAttachmentPayload) []domain.Attachment {
	if len(src) == 0 {
		return nil
	}

	out := make([]domain.Attachment, 0, len(src))
	for _, att := range src {
		out = append(out, domain.Attachment{
			ID:           att.StorageKey,
			StorageKey:   att.StorageKey,
			FileName:     att.FileName,
			FileSizeByte: att.FileSize,
			MimeType:     att.MimeType,
			FileURL:      att.FileURL,
			ContentID:    att.ContentID,
			Disposition:  att.Disposition,
			Inline:       att.Inline,
		})
	}
	return out
}
