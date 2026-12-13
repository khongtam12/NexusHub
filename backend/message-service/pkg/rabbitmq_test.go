package redis

import (
	"testing"

	amqp "github.com/rabbitmq/amqp091-go"
)

func TestDrainReturned_nhanRaTinBiTraVe(t *testing.T) {
	p := &MessagePublisher{returns: make(chan amqp.Return, 4)}
	p.returns <- amqp.Return{MessageId: "tin-khac"}
	p.returns <- amqp.Return{MessageId: "m1"}

	if !p.drainReturned("m1") {
		t.Fatal("phai nhan ra tin m1 bi broker tra ve")
	}
	if len(p.returns) != 0 {
		t.Fatalf("phai rut het kenh tra ve, con %d", len(p.returns))
	}
}

func TestDrainReturned_khongCoTinTraVe(t *testing.T) {
	p := &MessagePublisher{returns: make(chan amqp.Return, 4)}

	if p.drainReturned("m1") {
		t.Fatal("khong co gi bi tra ve thi khong duoc bao loi")
	}
}

func TestDrainReturned_kenhDaDong(t *testing.T) {
	returns := make(chan amqp.Return, 1)
	close(returns)
	p := &MessagePublisher{returns: returns}

	if p.drainReturned("m1") {
		t.Fatal("kenh da dong khong co tin nao bi tra ve")
	}
}

func TestPublisherConnectDoesNotExposeMalformedURI(t *testing.T) {
	publisher := &MessagePublisher{url: "amqp://app:fake-password%zz@rabbitmq/vhost?token=fake-token"}
	if err := publisher.connect(); err == nil || err.Error() != "invalid RabbitMQ connection URI" {
		t.Fatalf("expected sanitized connection error, got %v", err)
	}
}
