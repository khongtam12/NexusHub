package consumer

import (
	"context"
	"encoding/json"
	"fmt"
	"log"

	"github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

const (
	inboundExchange    = "channel.inbound.events"
	inboundQueue       = "channel.inbound.message"
	inboundKey         = "inbound.message.created"
	inboundDlq         = "channel.inbound.message.dlq"
	inboundDlx         = "channel.inbound.message.dlx"
	inboundRetryHeader = "x-inbound-retry-count"
)

var retryQueues = []struct {
	name string
	ttl  int
}{
	{"channel.inbound.message.retry.10s", 10000},
	{"channel.inbound.message.retry.1m", 60000},
	{"channel.inbound.message.retry.5m", 300000},
	{"channel.inbound.message.retry.30m", 1800000},
}

type InboundMessageConsumer struct{ service domain.MessageService }

func NewInboundMessageConsumer(service domain.MessageService) *InboundMessageConsumer {
	return &InboundMessageConsumer{service: service}
}

func (c *InboundMessageConsumer) StartConsuming(ctx context.Context) {
	if rabbitPkg.Client == nil || rabbitPkg.Client.Conn == nil {
		log.Printf("[InboundConsumer] RabbitMQ unavailable")
		return
	}
	ch, err := rabbitPkg.Client.Conn.Channel()
	if err != nil {
		log.Printf("[InboundConsumer] open channel: %v", err)
		return
	}
	defer ch.Close()
	if err = ch.ExchangeDeclare(inboundExchange, "topic", true, false, false, false, nil); err != nil {
		log.Printf("[InboundConsumer] declare exchange: %v", err)
		return
	}
	if err = ch.ExchangeDeclare(inboundDlx, "direct", true, false, false, false, nil); err != nil {
		log.Printf("[InboundConsumer] declare DLX: %v", err)
		return
	}
	if _, err = ch.QueueDeclare(inboundQueue, true, false, false, false, amqp091.Table{
		"x-dead-letter-exchange": inboundDlx, "x-dead-letter-routing-key": inboundQueue,
	}); err != nil {
		log.Printf("[InboundConsumer] declare main queue: %v", err)
		return
	}
	if _, err = ch.QueueDeclare(inboundDlq, true, false, false, false, nil); err != nil {
		log.Printf("[InboundConsumer] declare DLQ: %v", err)
		return
	}
	for _, retry := range retryQueues {
		if _, err = ch.QueueDeclare(retry.name, true, false, false, false, amqp091.Table{
			"x-message-ttl": retry.ttl, "x-dead-letter-exchange": inboundExchange,
			"x-dead-letter-routing-key": inboundKey,
		}); err != nil {
			log.Printf("[InboundConsumer] declare retry queue %s: %v", retry.name, err)
			return
		}
	}
	if err = ch.QueueBind(inboundQueue, inboundKey, inboundExchange, false, nil); err != nil {
		log.Printf("[InboundConsumer] bind main queue: %v", err)
		return
	}
	if err = ch.QueueBind(inboundDlq, inboundQueue, inboundDlx, false, nil); err != nil {
		log.Printf("[InboundConsumer] bind DLQ: %v", err)
		return
	}
	deliveries, err := ch.Consume(inboundQueue, "message-service-inbound", false, false, false, false, nil)
	if err != nil {
		log.Printf("[InboundConsumer] consume: %v", err)
		return
	}
	log.Printf("[InboundConsumer] Started consuming queue: %s", inboundQueue)
	for {
		select {
		case <-ctx.Done():
			return
		case d, ok := <-deliveries:
			if !ok {
				return
			}
			c.handle(ctx, ch, d)
		}
	}
}

func (c *InboundMessageConsumer) handle(ctx context.Context, ch *amqp091.Channel, d amqp091.Delivery) {
	var request dto.SendMessageRequest
	if err := json.Unmarshal(d.Body, &request); err != nil {
		_ = d.Reject(false)
		return
	}
	if err := c.resolveFacebookReply(ctx, &request); err != nil {
		log.Printf("[InboundConsumer] resolve inbound reply failed: %v", err)
		c.retryOrDeadLetter(ch, d)
		return
	}
	if _, err := c.service.SendMessage(ctx, request.ToDomain()); err != nil {
		log.Printf("[InboundConsumer] save inbound message failed: %v", err)
		c.retryOrDeadLetter(ch, d)
		return
	}
	_ = d.Ack(false)
}

// Reply mapping happens in the durable consumer, not in the Facebook webhook. Facebook can
// deliver a reply before its original message has reached Message Service; that case is retried.
func (c *InboundMessageConsumer) resolveFacebookReply(ctx context.Context, request *dto.SendMessageRequest) error {
	if request == nil || request.Reply != nil || request.Payload == nil {
		return nil
	}
	rawTarget, ok := request.Payload["facebookReplyToChannelMessageId"]
	if !ok {
		return nil
	}
	target, ok := rawTarget.(string)
	if !ok || target == "" {
		return nil
	}
	original, err := c.service.FindByChannelMessageID(ctx, request.TenantID, target)
	if err != nil {
		return fmt.Errorf("original reply message %s is not available yet: %w", target, err)
	}
	request.Reply = &domain.Reply{
		OriginalMessageID: original.ID,
		SenderID:          original.SenderID,
		SenderName:        original.SenderName,
		MessageType:       string(original.MessageType),
		Content:           original.Content,
		Attachments:       original.Attachments,
	}
	return nil
}

func (c *InboundMessageConsumer) retryOrDeadLetter(ch *amqp091.Channel, d amqp091.Delivery) {
	attempt := 0
	if value, ok := d.Headers[inboundRetryHeader].(int32); ok {
		attempt = int(value)
	}
	if attempt >= len(retryQueues) {
		_ = d.Reject(false)
		return
	}
	headers := amqp091.Table{}
	for key, value := range d.Headers {
		headers[key] = value
	}
	headers[inboundRetryHeader] = int32(attempt + 1)
	if err := ch.Publish("", retryQueues[attempt].name, false, false, amqp091.Publishing{
		ContentType: d.ContentType, DeliveryMode: amqp091.Persistent, MessageId: d.MessageId,
		Headers: headers, Body: d.Body,
	}); err != nil {
		_ = d.Nack(false, true)
		return
	}
	_ = d.Ack(false)
}
