package rabbitmq

import (
	"errors"
	"fmt"
	"log"
	"net"
	"net/url"
	"os"
	"strconv"
	"sync"
	"syscall"
	"time"

	amqp "github.com/rabbitmq/amqp091-go"
)

// Client là singleton RabbitMQ – truy cập từ bất kỳ package nào bằng rabbitmq.Client
var Client *RabbitMQ

// RabbitMQ giữ Connection và Channel dùng chung.
type RabbitMQ struct {
	mu      sync.Mutex
	url     string
	Conn    *amqp.Connection
	Channel *amqp.Channel
}

const (
	defaultConnectAttempts = 20
	defaultConnectDelay    = 3 * time.Second
)

// Connect khởi tạo kết nối RabbitMQ và gán vào Client.
// Gọi 1 lần trong main.go trước khi start server.
// RabbitMQ thường khởi động chậm hơn service, nên thử lại vài lần trước khi bỏ cuộc.
func Connect() {
	url := os.Getenv("RABBITMQ_URL")
	if url == "" {
		url = "amqp://guest:guest@localhost:5672/"
	}

	attempts := envInt("RABBITMQ_CONNECT_ATTEMPTS", defaultConnectAttempts)
	delay := time.Duration(envInt("RABBITMQ_CONNECT_DELAY_SECONDS", int(defaultConnectDelay/time.Second))) * time.Second

	var conn *amqp.Connection
	var err error
	for attempt := 1; attempt <= attempts; attempt++ {
		conn, err = Dial(url)
		if err == nil {
			break
		}
		if attempt < attempts {
			log.Printf("[RabbitMQ] Connect attempt %d/%d failed: %s - retrying in %s", attempt, attempts, err, delay)
			time.Sleep(delay)
		}
	}
	if err != nil {
		log.Fatalf("[RabbitMQ] Failed to connect after %d attempts: %s", attempts, err)
	}

	ch, err := conn.Channel()
	if err != nil {
		log.Fatalf("[RabbitMQ] Failed to open channel: %s", err)
	}

	Client = &RabbitMQ{
		url:     url,
		Conn:    conn,
		Channel: ch,
	}

	log.Print("[RabbitMQ] Connected to broker")
}

// OpenChannel mở một AMQP channel riêng cho từng consumer và tự động dial lại
// nếu connection hiện tại đã đóng.
func OpenChannel() (*amqp.Channel, error) {
	if Client == nil {
		return nil, fmt.Errorf("rabbitmq client is not initialized")
	}

	Client.mu.Lock()
	defer Client.mu.Unlock()

	if Client.Conn == nil || Client.Conn.IsClosed() {
		url := Client.url
		if url == "" {
			url = os.Getenv("RABBITMQ_URL")
			if url == "" {
				url = "amqp://guest:guest@localhost:5672/"
			}
		}
		conn, err := Dial(url)
		if err != nil {
			return nil, fmt.Errorf("dial rabbitmq: %w", err)
		}
		Client.Conn = conn
		if sharedCh, err := conn.Channel(); err == nil {
			Client.Channel = sharedCh
		}
		log.Print("[RabbitMQ] Reconnected to broker")
	}

	ch, err := Client.Conn.Channel()
	if err != nil {
		return nil, fmt.Errorf("open rabbitmq channel: %w", err)
	}
	return ch, nil
}

// Dial keeps raw driver errors out of callers' logs. URI parsing errors can
// contain the full URI, and broker error descriptions can contain user data.
func Dial(uri string) (*amqp.Connection, error) {
	conn, err := amqp.Dial(uri)
	if err != nil {
		return nil, safeDialError(err)
	}
	return conn, nil
}

func safeDialError(err error) error {
	var uriErr *url.Error
	var brokerErr *amqp.Error
	var dnsErr *net.DNSError
	var networkErr net.Error
	switch {
	case errors.As(err, &uriErr):
		return errors.New("invalid RabbitMQ connection URI")
	case errors.As(err, &brokerErr):
		if brokerErr.Code == amqp.AccessRefused {
			return fmt.Errorf("RabbitMQ authentication or access refused (AMQP %d)", brokerErr.Code)
		}
		return fmt.Errorf("RabbitMQ handshake failed (AMQP %d)", brokerErr.Code)
	case errors.Is(err, syscall.ECONNREFUSED):
		return errors.New("RabbitMQ connection refused")
	case errors.As(err, &dnsErr):
		return errors.New("RabbitMQ DNS lookup failed")
	case errors.As(err, &networkErr) && networkErr.Timeout():
		return errors.New("RabbitMQ connection timed out")
	default:
		return errors.New("RabbitMQ connection failed; check broker availability, TLS and connection configuration")
	}
}

func envInt(key string, fallback int) int {
	value, err := strconv.Atoi(os.Getenv(key))
	if err != nil || value < 1 {
		return fallback
	}
	return value
}

// Close đóng channel và connection – gọi defer trong main.go.
func Close() {
	if Client == nil {
		return
	}
	Client.mu.Lock()
	defer Client.mu.Unlock()
	if Client.Channel != nil {
		_ = Client.Channel.Close()
	}
	if Client.Conn != nil {
		_ = Client.Conn.Close()
	}
}
