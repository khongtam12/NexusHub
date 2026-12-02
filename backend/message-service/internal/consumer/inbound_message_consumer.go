package consumer

import (
	"context"
	"encoding/json"
	"log"
	"slices"
	"strings"
	"time"

	"github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

const (
	inboundExchange           = "channel.inbound.events"
	inboundQueue              = "channel.inbound.message"
	inboundKey                = "inbound.message.created"
	inboundDlq                = "channel.inbound.message.dlq"
	inboundDlx                = "channel.inbound.message.dlx"
	inboundRetryHeader        = "x-inbound-retry-count"
	inboundReplyLookupTimeout = time.Second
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
	for {
		if ctx.Err() != nil {
			return
		}
		ch, err := rabbitPkg.OpenChannel()
		if err != nil {
			log.Printf("[InboundConsumer] open channel: %v (retrying in %s)", err, emailConsumerReconnectDelay)
			if !waitForReconnect(ctx, emailConsumerReconnectDelay) {
				return
			}
			continue
		}
		c.consumeLoop(ctx, ch)
		_ = ch.Close()
		if !waitForReconnect(ctx, emailConsumerReconnectDelay) {
			return
		}
	}
}

func (c *InboundMessageConsumer) consumeLoop(ctx context.Context, ch *amqp091.Channel) {
	if err := ch.ExchangeDeclare(inboundExchange, "topic", true, false, false, false, nil); err != nil {
		log.Printf("[InboundConsumer] declare exchange: %v", err)
		return
	}
	if err := ch.ExchangeDeclare(inboundDlx, "direct", true, false, false, false, nil); err != nil {
		log.Printf("[InboundConsumer] declare DLX: %v", err)
		return
	}
	if _, err := ch.QueueDeclare(inboundQueue, true, false, false, false, amqp091.Table{
		"x-dead-letter-exchange": inboundDlx, "x-dead-letter-routing-key": inboundQueue,
	}); err != nil {
		log.Printf("[InboundConsumer] declare main queue: %v", err)
		return
	}
	if _, err := ch.QueueDeclare(inboundDlq, true, false, false, false, nil); err != nil {
		log.Printf("[InboundConsumer] declare DLQ: %v", err)
		return
	}
	for _, retry := range retryQueues {
		if _, err := ch.QueueDeclare(retry.name, true, false, false, false, amqp091.Table{
			"x-message-ttl": retry.ttl, "x-dead-letter-exchange": inboundExchange,
			"x-dead-letter-routing-key": inboundKey,
		}); err != nil {
			log.Printf("[InboundConsumer] declare retry queue %s: %v", retry.name, err)
			return
		}
	}
	if err := ch.QueueBind(inboundQueue, inboundKey, inboundExchange, false, nil); err != nil {
		log.Printf("[InboundConsumer] bind main queue: %v", err)
		return
	}
	if err := ch.QueueBind(inboundDlq, inboundQueue, inboundDlx, false, nil); err != nil {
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
				log.Printf("[InboundConsumer] channel closed for queue %s, reconnecting...", inboundQueue)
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
	if err := c.saveInboundMessage(ctx, &request); err != nil {
		log.Printf("[InboundConsumer] save inbound message failed: %v", err)
		c.retryOrDeadLetter(ch, d)
		return
	}
	_ = d.Ack(false)
}

func (c *InboundMessageConsumer) saveInboundMessage(ctx context.Context, request *dto.SendMessageRequest) error {
	c.resolveProviderReply(ctx, request)
	_, err := c.service.SendMessage(ctx, request.ToDomain())
	return err
}

// Quoting is optional enrichment: an unavailable original must never block saving a customer message.
// Keep the platform reference in Payload even when there is no safe quote to attach.
func (c *InboundMessageConsumer) resolveProviderReply(ctx context.Context, request *dto.SendMessageRequest) {
	if request.Reply != nil || request.Payload == nil || request.IsInternal ||
		request.Direction != domain.DirectionInbound || request.SenderType != domain.SenderCustomer ||
		request.TenantID == "" || request.ConversationID == "" {
		return
	}
	platform, rest, _ := strings.Cut(request.ChannelMessageID, ":")
	channel, _, _ := strings.Cut(rest, ":")
	var key string
	switch platform {
	case "facebook":
		key = "facebookReplyToChannelMessageId"
	case "instagram":
		key = "instagramReplyToChannelMessageId"
	default:
		return
	}
	target, ok := request.Payload[key].(string)
	prefix := platform + ":" + channel + ":"
	if !ok || channel == "" || !strings.HasPrefix(target, prefix) ||
		len(target) == len(prefix) || target == request.ChannelMessageID {
		return
	}
	lookupCtx, cancel := context.WithTimeout(ctx, inboundReplyLookupTimeout)
	defer cancel()
	original, err := c.service.FindProviderReplyTarget(lookupCtx, request.TenantID, request.ConversationID, target)
	if err != nil || original == nil {
		log.Print("[InboundConsumer] Provider quote unavailable; saving customer message without quote")
		return
	}
	if original.ID == "" || original.TenantID != request.TenantID ||
		original.ConversationID != request.ConversationID ||
		original.IsInternal || original.Direction == domain.DirectionInternal {
		return
	}
	matches := func(mid string) bool {
		return mid != "" && (original.ChannelMessageID == mid || slices.Contains(original.ChannelMessageAliases, mid))
	}
	if !matches(target) && !matches(domain.InstagramReplyMIDAlternative(target)) {
		return
	}
	request.Reply = &domain.Reply{
		OriginalMessageID: original.ID,
		SenderID:          original.SenderID,
		SenderName:        original.SenderName,
		MessageType:       string(original.MessageType),
		Content:           original.Content,
		Attachments:       original.Attachments,
	}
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
