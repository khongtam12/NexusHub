package consumer

import (
	"context"
	"encoding/json"
	"fmt"
	"log"
	"strconv"
	"time"

	"github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

const EmailSaveQueueName = "message:email-save-topic"
const EmailProcessingFailedQueue = "email.processing.failed"
const maxEmailRetries = 3
const retryHeader = "x-email-retry-count"
const emailMessageSaveTimeout = 10 * time.Second

type EmailConsumer struct {
	messageService domain.MessageService
}

func NewEmailConsumer(msgSvc domain.MessageService) *EmailConsumer {
	return &EmailConsumer{messageService: msgSvc}
}

func (c *EmailConsumer) StartConsuming(ctx context.Context) {
	if rabbitPkg.Client == nil || rabbitPkg.Client.Channel == nil {
		log.Printf("[EmailConsumer] RabbitMQ Client or Channel is nil. Cannot start consuming.")
		return
	}

	ch := rabbitPkg.Client.Channel
	q, err := ch.QueueDeclare(EmailSaveQueueName, true, false, false, false, nil)
	if err != nil {
		log.Printf("[EmailConsumer] Failed to declare queue %s: %v", EmailSaveQueueName, err)
		return
	}
	if err := declareEmailFailedQueue(ch); err != nil {
		log.Printf("[EmailConsumer] Failed to declare queue %s: %v", EmailProcessingFailedQueue, err)
		return
	}

	msgs, err := ch.Consume(q.Name, "", false, false, false, false, nil)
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
		case delivery, ok := <-msgs:
			if !ok {
				log.Printf("[EmailConsumer] Channel closed for queue %s", EmailSaveQueueName)
				return
			}

			log.Printf("[EmailConsumer] Received email save delivery messageId=%s conversationId=%s", deliveryMessageID(delivery.Body), deliveryConversationID(delivery.Body))
			payload, err := c.handleMessage(delivery.Body)
			if err == nil {
				_ = delivery.Ack(false)
				continue
			}

			retryCount := emailRetryCount(delivery.Headers)
			log.Printf("[EmailConsumer] Failed to process email retry=%d/%d: %v", retryCount, maxEmailRetries, err)
			if retryCount < maxEmailRetries {
				if retryErr := republishEmailForRetry(ch, delivery, retryCount+1); retryErr != nil {
					log.Printf("[EmailConsumer] Failed to republish retry: %v", retryErr)
					_ = delivery.Nack(false, true)
					continue
				}
				_ = delivery.Ack(false)
				continue
			}

			if publishErr := publishEmailProcessingFailed(payload, err.Error()); publishErr != nil {
				log.Printf("[EmailConsumer] Failed to publish compensation event: %v", publishErr)
				_ = delivery.Nack(false, true)
				continue
			}
			log.Printf("[EmailConsumer] Published compensation event conversationId=%s attachmentCount=%d", payload.ConversationID, len(payload.Attachments))
			_ = delivery.Ack(false)
		}
	}
}

func (c *EmailConsumer) handleMessage(body []byte) (dto.SaveEmailMessagePayload, error) {
	var payload dto.SaveEmailMessagePayload
	if err := json.Unmarshal(body, &payload); err != nil {
		return payload, fmt.Errorf("unmarshal email payload: %w", err)
	}

	msgType := payload.MessageType
	if msgType == "" {
		msgType = string(domain.MessageTypeEmail)
	}
	receivedAt := payload.ReceivedAt
	if receivedAt.IsZero() {
		receivedAt = time.Now().UTC()
	}
	now := time.Now().UTC()
	msg := &domain.Message{
		ConversationID:     payload.ConversationID,
		TenantID:           payload.TenantID,
		Direction:          domain.MessageDirection(payload.Direction),
		SenderType:         domain.SenderType(payload.SenderType),
		SenderID:           payload.SenderID,
		SenderName:         payload.SenderName,
		MessageType:        domain.MessageType(msgType),
		Content:            payload.Content,
		ContentHTML:        payload.ContentHTML,
		RawEmailStorageKey: payload.RawEmailStorageKey,
		RawEmailURL:        payload.RawEmailURL,
		ChannelMessageID:   payload.ChannelMessageID,
		Payload:            payload.Payload,
		Attachments:        mapAttachments(payload.Attachments),
		DeliveryStatus:     domain.DeliveryStatusDelivered,
		SentAt:             receivedAt,
		CreatedAt:          now,
		UpdatedAt:          now,
	}

	ctx, cancel := context.WithTimeout(context.Background(), emailMessageSaveTimeout)
	defer cancel()
	if _, err := c.messageService.SendMessage(ctx, msg); err != nil {
		return payload, fmt.Errorf("save email message: %w", err)
	}
	return payload, nil
}

func deliveryMessageID(body []byte) string {
	var payload dto.SaveEmailMessagePayload
	if err := json.Unmarshal(body, &payload); err != nil {
		return "<invalid-payload>"
	}
	return payload.ChannelMessageID
}

func deliveryConversationID(body []byte) string {
	var payload dto.SaveEmailMessagePayload
	if err := json.Unmarshal(body, &payload); err != nil {
		return "<invalid-payload>"
	}
	return payload.ConversationID
}

func emailRetryCount(headers amqp091.Table) int {
	if headers == nil {
		return 0
	}
	switch value := headers[retryHeader].(type) {
	case int:
		return value
	case int32:
		return int(value)
	case int64:
		return int(value)
	case string:
		count, err := strconv.Atoi(value)
		if err == nil {
			return count
		}
	}
	return 0
}

func republishEmailForRetry(ch *amqp091.Channel, delivery amqp091.Delivery, retryCount int) error {
	headers := amqp091.Table{}
	for key, value := range delivery.Headers {
		headers[key] = value
	}
	headers[retryHeader] = retryCount
	return ch.Publish("", EmailSaveQueueName, false, false, amqp091.Publishing{
		ContentType:  delivery.ContentType,
		Headers:      headers,
		DeliveryMode: amqp091.Persistent,
		Body:         delivery.Body,
	})
}

func mapAttachments(src []dto.EmailAttachmentPayload) []domain.Attachment {
	if len(src) == 0 {
		return nil
	}
	out := make([]domain.Attachment, 0, len(src))
	for _, att := range src {
		out = append(out, domain.Attachment{
			ID: att.StorageKey, StorageKey: att.StorageKey, FileName: att.FileName,
			FileSizeByte: att.FileSize, MimeType: att.MimeType, FileURL: att.FileURL,
			ContentID: att.ContentID, Disposition: att.Disposition, Inline: att.Inline,
		})
	}
	return out
}

func declareEmailFailedQueue(ch *amqp091.Channel) error {
	_, err := ch.QueueDeclare(EmailProcessingFailedQueue, true, false, false, false, nil)
	return err
}

func publishEmailProcessingFailed(payload dto.SaveEmailMessagePayload, reason string) error {
	event := dto.EmailProcessingFailedEvent{
		EventID:  fmt.Sprintf("%s-%d", payload.ChannelMessageID, time.Now().UnixNano()),
		TenantID: payload.TenantID, MessageID: payload.ChannelMessageID,
		ConversationID: payload.ConversationID, Source: "MESSAGE_SERVICE",
		Reason: reason, OccurredAt: time.Now().UTC().Format(time.RFC3339),
	}
	for _, attachment := range payload.Attachments {
		if attachment.StorageKey != "" {
			event.StorageKeys = append(event.StorageKeys, attachment.StorageKey)
		}
	}
	body, err := json.Marshal(event)
	if err != nil {
		return err
	}
	return rabbitPkg.Client.Channel.Publish("", EmailProcessingFailedQueue, false, false, amqp091.Publishing{
		ContentType: "application/json", DeliveryMode: amqp091.Persistent, Body: body,
	})
}
