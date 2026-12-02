package rabbitmq

import (
	"log"
	"os"
	"strconv"
	"time"

	amqp "github.com/rabbitmq/amqp091-go"
)

// Client là singleton RabbitMQ – truy cập từ bất kỳ package nào bằng rabbitmq.Client
var Client *RabbitMQ

// RabbitMQ giữ Connection và Channel dùng chung.
type RabbitMQ struct {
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
		conn, err = amqp.Dial(url)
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
		Conn:    conn,
		Channel: ch,
	}

	log.Printf("[RabbitMQ] Connected to %s", url)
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
	if Client.Channel != nil {
		_ = Client.Channel.Close()
	}
	if Client.Conn != nil {
		_ = Client.Conn.Close()
	}
}
