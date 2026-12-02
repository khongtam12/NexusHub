package rabbitmq

import "testing"

func TestRedactURL(t *testing.T) {
	tests := []struct {
		name string
		raw  string
		want string
	}{
		{
			name: "strips username and password",
			raw:  "amqp://admin:s3cr3t@rabbitmq:5672/vhost",
			want: "amqp://admin:xxxxx@rabbitmq:5672/vhost",
		},
		{
			name: "preserves url without credentials",
			raw:  "amqp://rabbitmq:5672/",
			want: "amqp://rabbitmq:5672/",
		},
		{
			name: "redacts invalid url",
			raw:  "://bad-url",
			want: "<redacted>",
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := redactURL(tc.raw); got != tc.want {
				t.Fatalf("redactURL(%q) = %q, want %q", tc.raw, got, tc.want)
			}
		})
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

