package main

import (
	"context"
	"fmt"
	"log"
	"time"

	"github.com/gin-gonic/gin"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"

	"iuh.fit/message-service/config"
	"iuh.fit/message-service/internal/consumer"
	"iuh.fit/message-service/internal/conversationtenant"
	"iuh.fit/message-service/internal/membership"
	httpController "iuh.fit/message-service/internal/controller/http"
	wsController "iuh.fit/message-service/internal/controller/websocket"
	"iuh.fit/message-service/internal/realtime"
	mongorepo "iuh.fit/message-service/internal/repository/mongo"
	"iuh.fit/message-service/internal/service"
	redisPkg "iuh.fit/message-service/pkg"
	rabbitPkg "iuh.fit/message-service/pkg/rabbitmq"
)

func main() {
	// 1. Load config
	cfg, err := config.Load()
	if err != nil {
		log.Fatalf("Failed to load config: %v", err)
	}

	// 2. Connect MongoDB (using mongo-driver v2)
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	client, err := mongo.Connect(options.Client().ApplyURI(cfg.MongoURI))
	if err != nil {
		log.Fatalf("Failed to connect MongoDB: %v", err)
	}
	defer func() {
		if err := client.Disconnect(ctx); err != nil {
			log.Printf("Error disconnecting MongoDB: %v", err)
		}
	}()

	db := client.Database(cfg.DatabaseName)
	log.Printf("Connected to MongoDB database: %s", cfg.DatabaseName)

	// 3. Init layers (Repo -> Service -> Controller)
	repo := mongorepo.NewMessageRepository(db)
	rdb := redisPkg.NewRedisClient(cfg.RedisAddr)

	// 4. Connect RabbitMQ
	rabbitPkg.Connect()
	defer rabbitPkg.Close()

	conversationTenants := conversationtenant.NewHTTPResolver()
	hub := realtime.NewHub()
	hub.SetConversationTenants(conversationTenants)
	go hub.Run()
	realtimeSvc := service.NewRealtimeService(hub, conversationTenants)

	publisher := redisPkg.NewMessagePublisher(cfg.RabbitMQURL)
	defer publisher.Close()

	svc := service.NewMessageService(repo, rdb, realtimeSvc, publisher)

	outbox := service.NewOutboxRepublisher(repo, publisher)
	go outbox.Run(context.Background())

	emailConsumer := consumer.NewEmailConsumer(svc)
	go emailConsumer.StartConsuming(context.Background())
	go emailConsumer.StartOutboundConsuming(context.Background())
	inboundConsumer := consumer.NewInboundMessageConsumer(svc)
	go inboundConsumer.StartConsuming(context.Background())
	inboundReactionConsumer := consumer.NewInboundReactionConsumer(svc)
	go inboundReactionConsumer.StartConsuming(context.Background())

	subscriber := service.NewConversationEventSubscriber(rdb, realtimeSvc)
	go subscriber.Run(context.Background())

	aiProcessSub := service.NewAIProcessSubscriber(rdb, realtimeSvc)
	go aiProcessSub.Run(context.Background())

	sessionRevocationSub := service.NewSessionRevocationSubscriber(rdb, hub)
	go sessionRevocationSub.Run(context.Background())

	r := gin.Default()

	// Health check endpoint
	r.GET("/health", func(c *gin.Context) {
		c.JSON(200, gin.H{"status": "UP", "service": "message-service"})
	})

	httpController.NewMessageController(r, svc)
	presenceSvc := service.NewPresenceService(rdb)
	wsController.NewRealtimeController(r, hub, presenceSvc, membership.NewClientFromEnv())

	// 4. Run HTTP server
	addr := fmt.Sprintf(":%s", cfg.Port)
	log.Printf("Message Service starting on port %s...", cfg.Port)
	if err := r.Run(addr); err != nil {
		log.Fatalf("Failed to start server: %v", err)
	}
}
