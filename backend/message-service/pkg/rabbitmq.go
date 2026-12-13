package redis

import (
	"context"
	"encoding/json"
	"errors"
	"log"
	"sync"
	"time"

	amqp "github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/dto"
	"iuh.fit/message-service/pkg/rabbitmq"
)

const (
	MessageEventsExchange = "message.events"

	MessageCreatedRoutingKey         = "message.created"
	MessageReactionChangedRoutingKey = "message.reaction_changed"
)

type MessagePublisher struct {
	url string

	mu      sync.Mutex
	conn    *amqp.Connection
	ch      *amqp.Channel
	returns chan amqp.Return
}

var ErrUnroutable = errors.New("su kien khong route duoc toi queue nao")

func NewMessagePublisher(url string) *MessagePublisher {
	if url == "" {
		return nil
	}
	p := &MessagePublisher{url: url}
	if err := p.connect(); err != nil {
		log.Printf("RabbitMQ chua ket noi duoc luc khoi dong (se thu lai khi publish): %v", err)
	}
	return p
}

func (p *MessagePublisher) connect() error {
	conn, err := rabbitmq.Dial(p.url)
	if err != nil {
		return err
	}
	ch, err := conn.Channel()
	if err != nil {
		conn.Close()
		return err
	}
	if err := ch.ExchangeDeclare(MessageEventsExchange, "topic", true, false, false, false, nil); err != nil {
		ch.Close()
		conn.Close()
		return err
	}
	if err := ch.Confirm(false); err != nil {
		ch.Close()
		conn.Close()
		return err
	}

	p.returns = ch.NotifyReturn(make(chan amqp.Return, 16))
	p.conn = conn
	p.ch = ch
	return nil
}

func (p *MessagePublisher) ensureChannel() (*amqp.Channel, error) {
	if p.ch != nil && !p.ch.IsClosed() && p.conn != nil && !p.conn.IsClosed() {
		return p.ch, nil
	}
	if p.conn != nil && !p.conn.IsClosed() {
		p.conn.Close()
	}
	if err := p.connect(); err != nil {
		return nil, err
	}
	return p.ch, nil
}

func (p *MessagePublisher) PublishMessageReactionChanged(ctx context.Context, event dto.MessageReactionChangedEvent) error {
	if p == nil {
		return nil
	}
	data, err := json.Marshal(event)
	if err != nil {
		return err
	}

	p.mu.Lock()
	defer p.mu.Unlock()

	ch, err := p.ensureChannel()
	if err != nil {
		return err
	}

	publishCtx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	confirm, err := ch.PublishWithDeferredConfirmWithContext(
		publishCtx,
		MessageEventsExchange,
		MessageReactionChangedRoutingKey,
		true,
		false,
		amqp.Publishing{
			ContentType:   "application/json",
			MessageId:     event.MessageID + ":" + event.UserID + ":" + event.Emoji,
			DeliveryMode:  amqp.Persistent,
			Timestamp:     time.Now(),
			CorrelationId: event.ConversationID,
			Type:          event.Type,
			Body:          data,
		},
	)
	if err != nil {
		return err
	}

	ok, err := confirm.WaitContext(publishCtx)
	if err != nil {
		return err
	}
	if !ok {
		return amqp.ErrClosed
	}
	if p.drainReturned(event.MessageID + ":" + event.UserID + ":" + event.Emoji) {
		return ErrUnroutable
	}
	return nil
}

func (p *MessagePublisher) PublishMessageCreated(ctx context.Context, event dto.MessageCreateEvent) error {
	if p == nil {
		return nil
	}
	data, err := json.Marshal(event)
	if err != nil {
		return err
	}

	p.mu.Lock()
	defer p.mu.Unlock()

	ch, err := p.ensureChannel()
	if err != nil {
		return err
	}

	publishCtx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	confirm, err := ch.PublishWithDeferredConfirmWithContext(
		publishCtx,
		MessageEventsExchange,
		MessageCreatedRoutingKey,
		true,
		false,
		amqp.Publishing{
			ContentType:  "application/json",
			MessageId:    event.MessageID,
			DeliveryMode: amqp.Persistent,
			Timestamp:    time.Now(),
			Body:         data,
		},
	)
	if err != nil {
		return err
	}

	ok, err := confirm.WaitContext(publishCtx)
	if err != nil {
		return err
	}
	if !ok {
		return amqp.ErrClosed
	}
	if p.drainReturned(event.MessageID) {
		return ErrUnroutable
	}
	return nil
}

func (p *MessagePublisher) drainReturned(messageID string) bool {
	returned := false
	for {
		select {
		case r, ok := <-p.returns:
			if !ok {
				return returned
			}
			if r.MessageId == messageID {
				returned = true
			}
		default:
			return returned
		}
	}
}

func (p *MessagePublisher) Close() {
	if p == nil {
		return
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.ch != nil && !p.ch.IsClosed() {
		p.ch.Close()
	}
	if p.conn != nil && !p.conn.IsClosed() {
		p.conn.Close()
	}
}
