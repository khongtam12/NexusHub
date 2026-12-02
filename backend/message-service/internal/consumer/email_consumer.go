package consumer

import (
	"context"
	"encoding/json"
	"fmt"
	"log"
	"strconv"
	"strings"
	"time"

	"github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

const EmailSaveQueueName = "message:email-save-topic"
const EmailOutboundSaveQueueName = "message:email-outbound-save-topic"
const EmailProcessingFailedQueue = "email.processing.failed"
const maxEmailRetries = 3
const retryHeader = "x-email-retry-count"
const emailMessageSaveTimeout = 10 * time.Second
const emailConsumerReconnectDelay = 3 * time.Second

type EmailConsumer struct {
	messageService domain.MessageService
}

func NewEmailConsumer(msgSvc domain.MessageService) *EmailConsumer {
	return &EmailConsumer{messageService: msgSvc}
}

func (c *EmailConsumer) StartConsuming(ctx context.Context) {
	for {
		if ctx.Err() != nil {
			log.Printf("[EmailConsumer] Stopping consumer for queue %s...", EmailSaveQueueName)
			return
		}

		ch, err := rabbitPkg.OpenChannel()
		if err != nil {
			log.Printf("[EmailConsumer] Failed to open RabbitMQ channel for %s: %v (retrying in %s)", EmailSaveQueueName, err, emailConsumerReconnectDelay)
			if !waitForReconnect(ctx, emailConsumerReconnectDelay) {
				return
			}
			continue
		}

		if err := c.consumeInboundLoop(ctx, ch); err != nil {
			log.Printf("[EmailConsumer] Consumer loop ended for %s: %v (reconnecting in %s)", EmailSaveQueueName, err, emailConsumerReconnectDelay)
		}
		_ = ch.Close()

		if !waitForReconnect(ctx, emailConsumerReconnectDelay) {
			return
		}
	}
}

func (c *EmailConsumer) consumeInboundLoop(ctx context.Context, ch *amqp091.Channel) error {
	q, err := ch.QueueDeclare(EmailSaveQueueName, true, false, false, false, nil)
	if err != nil {
		return fmt.Errorf("declare queue %s: %w", EmailSaveQueueName, err)
	}
	if err := declareEmailFailedQueue(ch); err != nil {
		return fmt.Errorf("declare queue %s: %w", EmailProcessingFailedQueue, err)
	}

	msgs, err := ch.Consume(q.Name, "", false, false, false, false, nil)
	if err != nil {
		return fmt.Errorf("register consumer on %s: %w", EmailSaveQueueName, err)
	}

	log.Printf("[EmailConsumer] Started consuming queue: %s", EmailSaveQueueName)
	for {
		select {
		case <-ctx.Done():
			log.Printf("[EmailConsumer] Stopping consumer for queue %s...", EmailSaveQueueName)
			return nil
		case delivery, ok := <-msgs:
			if !ok {
				return fmt.Errorf("channel closed for queue %s", EmailSaveQueueName)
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

			if publishErr := publishEmailProcessingFailed(ch, payload, "MESSAGE_PROCESSING_FAILED"); publishErr != nil {
				log.Printf("[EmailConsumer] Failed to publish compensation event: %v", publishErr)
				_ = delivery.Nack(false, true)
				continue
			}
			log.Printf("[EmailConsumer] Published compensation event conversationId=%s attachmentCount=%d", payload.ConversationID, len(payload.Attachments))
			_ = delivery.Ack(false)
		}
	}
}

func (c *EmailConsumer) StartOutboundConsuming(ctx context.Context) {
	for {
		if ctx.Err() != nil {
			log.Printf("[EmailOutboundConsumer] Stopping consumer for queue %s...", EmailOutboundSaveQueueName)
			return
		}

		ch, err := rabbitPkg.OpenChannel()
		if err != nil {
			log.Printf("[EmailOutboundConsumer] Failed to open RabbitMQ channel for %s: %v (retrying in %s)", EmailOutboundSaveQueueName, err, emailConsumerReconnectDelay)
			if !waitForReconnect(ctx, emailConsumerReconnectDelay) {
				return
			}
			continue
		}

		if err := c.consumeOutboundLoop(ctx, ch); err != nil {
			log.Printf("[EmailOutboundConsumer] Consumer loop ended for %s: %v (reconnecting in %s)", EmailOutboundSaveQueueName, err, emailConsumerReconnectDelay)
		}
		_ = ch.Close()

		if !waitForReconnect(ctx, emailConsumerReconnectDelay) {
			return
		}
	}
}

func (c *EmailConsumer) consumeOutboundLoop(ctx context.Context, ch *amqp091.Channel) error {
	q, err := ch.QueueDeclare(EmailOutboundSaveQueueName, true, false, false, false, nil)
	if err != nil {
		return fmt.Errorf("declare queue %s: %w", EmailOutboundSaveQueueName, err)
	}
	if err := declareEmailFailedQueue(ch); err != nil {
		return fmt.Errorf("declare queue %s: %w", EmailProcessingFailedQueue, err)
	}

	msgs, err := ch.Consume(q.Name, "", false, false, false, false, nil)
	if err != nil {
		return fmt.Errorf("consume queue %s: %w", EmailOutboundSaveQueueName, err)
	}

	log.Printf("[EmailOutboundConsumer] Started consuming queue: %s", EmailOutboundSaveQueueName)

	for {
		select {
		case <-ctx.Done():
			return nil
		case delivery, ok := <-msgs:
			if !ok {
				return fmt.Errorf("channel closed for queue %s", EmailOutboundSaveQueueName)
			}

			if err := c.handleOutboundMessage(delivery.Body); err != nil {
				retryCount := emailRetryCount(delivery.Headers)
				log.Printf("[EmailOutboundConsumer] Failed to save message retry=%d/%d: %v", retryCount, maxEmailRetries, err)

				if retryCount < maxEmailRetries {
					if retryErr := republishEmailForRetryToQueue(ch, delivery, retryCount+1, EmailOutboundSaveQueueName); retryErr != nil {
						log.Printf("[EmailOutboundConsumer] Failed to republish retry: %v", retryErr)
						_ = delivery.Nack(false, true)
						continue
					}
					_ = delivery.Ack(false)
					continue
				}

				if publishErr := publishOutboundProcessingFailed(ch, delivery.Body, "MESSAGE_PROCESSING_FAILED"); publishErr != nil {
					log.Printf("[EmailOutboundConsumer] Failed to publish compensation event: %v", publishErr)
					_ = delivery.Nack(false, true)
					continue
				}
				_ = delivery.Ack(false)
				continue
			}

			_ = delivery.Ack(false)
		}
	}
}

func waitForReconnect(ctx context.Context, delay time.Duration) bool {
	timer := time.NewTimer(delay)
	defer timer.Stop()
	select {
	case <-ctx.Done():
		return false
	case <-timer.C:
		return true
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
	receivedAt := payload.ReceivedAt.Time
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
	return republishEmailForRetryToQueue(ch, delivery, retryCount, EmailSaveQueueName)
}

func republishEmailForRetryToQueue(ch *amqp091.Channel, delivery amqp091.Delivery, retryCount int, queueName string) error {
	headers := amqp091.Table{}
	for key, value := range delivery.Headers {
		headers[key] = value
	}
	headers[retryHeader] = retryCount
	return ch.Publish("", queueName, false, false, amqp091.Publishing{
		ContentType:  delivery.ContentType,
		Headers:      headers,
		DeliveryMode: amqp091.Persistent,
		Body:         delivery.Body,
	})
}

func publishOutboundProcessingFailed(ch *amqp091.Channel, body []byte, reason string) error {
	var event dto.EmailOutboundMessageSaveEvent
	if err := json.Unmarshal(body, &event); err != nil {
		return fmt.Errorf("unmarshal outbound compensation event: %w", err)
	}

	failedEvent := dto.EmailProcessingFailedEvent{
		EventID:        fmt.Sprintf("%s-%d", event.EventID, time.Now().UnixNano()),
		TenantID:       event.TenantID,
		MessageID:      event.ProviderMessageID,
		ConversationID: event.ConversationID,
		Source:         "MESSAGE_SERVICE",
		Reason:         reason,
		OccurredAt:     time.Now().UTC().Format(time.RFC3339),
	}
	for _, attachment := range event.Attachments {
		if attachment.StorageKey != "" {
			failedEvent.StorageKeys = append(failedEvent.StorageKeys, attachment.StorageKey)
		}
	}

	payload, err := json.Marshal(failedEvent)
	if err != nil {
		return err
	}
	return ch.Publish("", EmailProcessingFailedQueue, false, false, amqp091.Publishing{
		ContentType: "application/json", DeliveryMode: amqp091.Persistent, Body: payload,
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

func mapOutboundAttachments(src []dto.EmailAttachmentDto) []domain.Attachment {
	if len(src) == 0 {
		return []domain.Attachment{}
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

func declareEmailFailedQueue(ch *amqp091.Channel) error {
	_, err := ch.QueueDeclare(EmailProcessingFailedQueue, true, false, false, false, nil)
	return err
}

func publishEmailProcessingFailed(ch *amqp091.Channel, payload dto.SaveEmailMessagePayload, reason string) error {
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
	return ch.Publish("", EmailProcessingFailedQueue, false, false, amqp091.Publishing{
		ContentType: "application/json", DeliveryMode: amqp091.Persistent, Body: body,
	})
}

func (c *EmailConsumer) handleOutboundMessage(
	body []byte,
) error {
	var event dto.EmailOutboundMessageSaveEvent

	if err := json.Unmarshal(body, &event); err != nil {
		return fmt.Errorf(
			"unmarshal outbound email event: %w",
			err,
		)
	}

	if event.EventID == "" {
		return fmt.Errorf("outbound email eventId is required")
	}

	channelMessageID := event.ProviderMessageID
	if channelMessageID == "" {
		channelMessageID = event.EventID
	}

	message := &domain.Message{
		ConversationID: event.ConversationID,
		TenantID:       event.TenantID,

		Direction:   domain.DirectionOutbound,
		SenderType:  domain.SenderAgent,
		SenderID:    event.SenderID,
		SenderName:  event.SenderName,
		MessageType: domain.MessageTypeEmail,

		Content:     event.TextBody,
		ContentHTML: event.HTMLBody,

		ChannelMessageID: channelMessageID,

		Attachments: mapOutboundAttachments(event.Attachments),

		Payload: map[string]interface{}{
			"subject":             event.Subject,
			"mailboxEmail":        event.MailboxEmail,
			"mailboxConnectionId": event.MailboxConnectionID,
			"messageId":           event.ProviderMessageID,
			"inReplyTo":           event.InReplyTo,
			"references":          event.References,
		},

		DeliveryStatus: domain.DeliveryStatusDelivered,
		SentAt:         event.SentAt.Time,
		CreatedAt:      time.Now().UTC(),
		UpdatedAt:      time.Now().UTC(),
	}
	if event.ReplyToMessageID != "" {
		replyContent := strings.TrimSpace(event.Subject)
		if replyContent == "" {
			replyContent = "(no subject)"
		}
		message.Reply = domain.Reply{
			OriginalMessageID: event.ReplyToMessageID,
			SenderName:        "Original email",
			MessageType:       string(domain.MessageTypeEmail),
			Content:           replyContent,
			Attachments:       []domain.Attachment{},
		}
	}

	ctx, cancel := context.WithTimeout(
		context.Background(),
		emailMessageSaveTimeout,
	)
	defer cancel()

	_, err := c.messageService.SendMessage(ctx, message)
	if err != nil {
		return fmt.Errorf(
			"save outbound email message: %w",
			err,
		)
	}

	log.Printf(
		"[EmailConsumer] Outbound email message saved conversationId=%s eventId=%s",
		event.ConversationID,
		event.EventID,
	)

	return nil
}
