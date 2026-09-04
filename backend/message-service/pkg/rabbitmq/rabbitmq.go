package rabbitmq

import (
	"log"
	"os"

	amqp "github.com/rabbitmq/amqp091-go"
)

// Client là singleton RabbitMQ – truy cập từ bất kỳ package nào bằng rabbitmq.Client
var Client *RabbitMQ

// RabbitMQ giữ Connection và Channel dùng chung.
type RabbitMQ struct {
	Conn    *amqp.Connection
	Channel *amqp.Channel
}

// Connect khởi tạo kết nối RabbitMQ và gán vào Client.
// Gọi 1 lần trong main.go trước khi start server.
func Connect() {
	url := os.Getenv("RABBITMQ_URL")
	if url == "" {
		url = "amqp://guest:guest@localhost:5672/"
	}

	conn, err := amqp.Dial(url)
	if err != nil {
		log.Fatalf("[RabbitMQ] Failed to connect: %s", err)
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
