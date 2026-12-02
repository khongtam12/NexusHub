package consumer

import (
	"context"
	"encoding/json"
	"log"
	"strings"

	"github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

const (
	inboundReactionQueue = "channel.inbound.reaction"
	inboundReactionKey   = "inbound.reaction.changed"
	inboundReactionDlq   = "channel.inbound.reaction.dlq"
)

type InboundReactionConsumer struct{ service domain.MessageService }

func NewInboundReactionConsumer(service domain.MessageService) *InboundReactionConsumer {
	return &InboundReactionConsumer{service: service}
}

func (c *InboundReactionConsumer) StartConsuming(ctx context.Context) {
	for {
		if ctx.Err() != nil {
			return
		}
		ch, err := rabbitPkg.OpenChannel()
		if err != nil {
			log.Printf("[InboundReactionConsumer] open channel: %v (retrying in %s)", err, emailConsumerReconnectDelay)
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

func (c *InboundReactionConsumer) consumeLoop(ctx context.Context, ch *amqp091.Channel) {
	if err := ch.ExchangeDeclare(inboundExchange, "topic", true, false, false, false, nil); err != nil {
		log.Printf("[InboundReactionConsumer] declare exchange: %v", err)
		return
	}
	if _, err := ch.QueueDeclare(inboundReactionQueue, true, false, false, false, amqp091.Table{
		"x-dead-letter-exchange": inboundDlx, "x-dead-letter-routing-key": inboundReactionQueue,
	}); err != nil {
		log.Printf("[InboundReactionConsumer] declare queue: %v", err)
		return
	}
	if _, err := ch.QueueDeclare(inboundReactionDlq, true, false, false, false, nil); err != nil {
		log.Printf("[InboundReactionConsumer] declare DLQ: %v", err)
		return
	}
	for _, retry := range retryQueues {
		name := strings.Replace(retry.name, "channel.inbound.message", "channel.inbound.reaction", 1)
		if _, err := ch.QueueDeclare(name, true, false, false, false, amqp091.Table{
			"x-message-ttl": retry.ttl, "x-dead-letter-exchange": inboundExchange, "x-dead-letter-routing-key": inboundReactionKey,
		}); err != nil {
			log.Printf("[InboundReactionConsumer] declare retry queue %s: %v", name, err)
			return
		}
	}
	if err := ch.QueueBind(inboundReactionQueue, inboundReactionKey, inboundExchange, false, nil); err != nil {
		log.Printf("[InboundReactionConsumer] bind queue: %v", err)
		return
	}
	if err := ch.QueueBind(inboundReactionDlq, inboundReactionQueue, inboundDlx, false, nil); err != nil {
		log.Printf("[InboundReactionConsumer] bind DLQ: %v", err)
		return
	}
	deliveries, err := ch.Consume(inboundReactionQueue, "message-service-inbound-reaction", false, false, false, false, nil)
	if err != nil {
		log.Printf("[InboundReactionConsumer] consume: %v", err)
		return
	}
	log.Printf("[InboundReactionConsumer] Started consuming queue: %s", inboundReactionQueue)
	for {
		select {
		case <-ctx.Done():
			return
		case d, ok := <-deliveries:
			if !ok {
				log.Printf("[InboundReactionConsumer] channel closed for queue %s, reconnecting...", inboundReactionQueue)
				return
			}
			c.handle(ctx, ch, d)
		}
	}
}

func (c *InboundReactionConsumer) handle(ctx context.Context, ch *amqp091.Channel, d amqp091.Delivery) {
	var event dto.InboundReactionChangedEvent
	if err := json.Unmarshal(d.Body, &event); err != nil {
		_ = d.Reject(false)
		return
	}
	err := c.apply(ctx, event)
	if err != nil {
		log.Printf("[InboundReactionConsumer] apply reaction failed: %v", err)
		c.retryOrDeadLetter(ch, d)
		return
	}
	_ = d.Ack(false)
}

func (c *InboundReactionConsumer) apply(ctx context.Context, event dto.InboundReactionChangedEvent) error {
	source := "facebook"
	lookup := c.service.FindByChannelMessageID
	if strings.HasPrefix(event.TargetChannelMessageID, "instagram:") {
		source = "instagram"
		lookup = c.service.FindInstagramReactionTarget
	}
	original, err := lookup(ctx, event.TenantID, event.TargetChannelMessageID)
	if err != nil {
		return err
	}
	_, _, err = c.service.SetReaction(ctx, original.ID, domain.Reaction{Emoji: event.Emoji, UserID: event.UserID,
		UserName: event.UserName, UserAvatar: event.UserAvatar}, strings.EqualFold(event.Action, "unreact"), "CUSTOMER", source)
	return err
}

func (c *InboundReactionConsumer) retryOrDeadLetter(ch *amqp091.Channel, d amqp091.Delivery) {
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
	name := strings.Replace(retryQueues[attempt].name, "channel.inbound.message", "channel.inbound.reaction", 1)
	if err := ch.Publish("", name, false, false, amqp091.Publishing{ContentType: d.ContentType, DeliveryMode: amqp091.Persistent,
		MessageId: d.MessageId, Headers: headers, Body: d.Body}); err != nil {
		_ = d.Nack(false, true)
		return
	}
	_ = d.Ack(false)
}
