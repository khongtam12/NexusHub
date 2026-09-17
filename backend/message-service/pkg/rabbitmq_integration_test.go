//go:build integration

package redis

import (
	"context"
	"errors"
	"os"
	"testing"
	"time"

	amqp "github.com/rabbitmq/amqp091-go"
	"iuh.fit/message-service/internal/dto"
)

func TestIntegration_nhanRaTinKhongRouteDuocToiQueueNao(t *testing.T) {
	url := os.Getenv("RABBITMQ_URL")
	if url == "" {
		t.Skip("can RABBITMQ_URL")
	}
	ctx := context.Background()
	publisher := NewMessagePublisher(url)
	defer publisher.Close()

	err := publisher.PublishMessageCreated(ctx, dto.MessageCreateEvent{MessageID: "khong-co-queue-1"})
	if !errors.Is(err, ErrUnroutable) {
		t.Fatalf("chua co queue nao thi phai tra ErrUnroutable, nhan duoc: %v", err)
	}

	conn, err := amqp.Dial(url)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	ch, err := conn.Channel()
	if err != nil {
		t.Fatal(err)
	}
	queue, err := ch.QueueDeclare("", false, true, true, false, nil)
	if err != nil {
		t.Fatal(err)
	}
	if err := ch.QueueBind(queue.Name, MessageCreatedRoutingKey, MessageEventsExchange, false, nil); err != nil {
		t.Fatal(err)
	}

	if err := publisher.PublishMessageCreated(ctx, dto.MessageCreateEvent{MessageID: "co-queue-1"}); err != nil {
		t.Fatalf("da co queue thi publish phai thanh cong, nhan duoc: %v", err)
	}
	deadline := time.Now().Add(3 * time.Second)
	for time.Now().Before(deadline) {
		msg, ok, err := ch.Get(queue.Name, true)
		if err != nil {
			t.Fatal(err)
		}
		if ok {
			if msg.MessageId != "co-queue-1" {
				t.Fatalf("MessageId phai la co-queue-1, nhan duoc %q", msg.MessageId)
			}
			return
		}
		time.Sleep(100 * time.Millisecond)
	}
	t.Fatal("khong nhan duoc tin trong queue")
}
