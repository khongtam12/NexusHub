package rabbitmq

import (
	"errors"
	"net"
	"net/url"
	"syscall"
	"testing"

	amqp "github.com/rabbitmq/amqp091-go"
)

func TestSafeDialError(t *testing.T) {
	tests := []struct {
		name string
		err  error
		want string
	}{
		{
			name: "URI parse error with userinfo and query",
			err:  &url.Error{Op: "parse", URL: "amqp://app:secret@rabbitmq/?token=secret", Err: errors.New("invalid escape")},
			want: "invalid RabbitMQ connection URI",
		},
		{
			name: "broker refusal with an untrusted description",
			err:  &amqp.Error{Code: amqp.AccessRefused, Reason: "user app-secret not allowed"},
			want: "RabbitMQ authentication or access refused (AMQP 403)",
		},
		{
			name: "connection refused",
			err:  &net.OpError{Op: "dial", Net: "tcp", Err: syscall.ECONNREFUSED},
			want: "RabbitMQ connection refused",
		},
		{
			name: "unexpected error carrying the URI",
			err:  errors.New("could not connect to amqps://app:secret@rabbitmq/vhost?token=secret"),
			want: "RabbitMQ connection failed; check broker availability, TLS and connection configuration",
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := safeDialError(tc.err).Error(); got != tc.want {
				t.Fatalf("safeDialError returned %q, want %q", got, tc.want)
			}
		})
	}
}

func TestDialMalformedURIReportsOnlySafeMessage(t *testing.T) {
	conn, err := Dial("amqp://app:secret%zz@rabbitmq/vhost?token=secret")
	if conn != nil || err == nil || err.Error() != "invalid RabbitMQ connection URI" {
		t.Fatalf("expected a sanitized URI error, got connection=%t error=%v", conn != nil, err)
	}
}

func TestOpenChannelFailsWhenClientNil(t *testing.T) {
	prev := Client
	Client = nil
	t.Cleanup(func() { Client = prev })

	if _, err := OpenChannel(); err == nil {
		t.Fatal("expected error when rabbitmq Client is nil")
	}
}
