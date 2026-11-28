package main

import (
	"context"
	"fmt"
	"log"
	"net/http"
	"time"

	"github.com/gin-gonic/gin"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"

	"iuh.fit/message-service/config"
	"iuh.fit/message-service/internal/consumer"
	httpController "iuh.fit/message-service/internal/controller/http"
	wsController "iuh.fit/message-service/internal/controller/websocket"
	"iuh.fit/message-service/internal/conversationtenant"
	"iuh.fit/message-service/internal/membership"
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

	// 2. Connect MongoDB (using mongo-driver v2). mongo.Connect is lazy, so a
	// successful return does not prove that DNS, TLS and authentication work.
	client, err := mongo.Connect(options.Client().ApplyURI(cfg.MongoURI))
	if err != nil {
		log.Fatalf("Failed to create MongoDB client: %v", err)
	}
	defer func() {
		disconnectCtx, disconnectCancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer disconnectCancel()
		if err := client.Disconnect(disconnectCtx); err != nil {
			log.Printf("Error disconnecting MongoDB: %v", err)
		}
	}()

	startupCtx, startupCancel := context.WithTimeout(context.Background(), 15*time.Second)
	if err := client.Ping(startupCtx, nil); err != nil {
		startupCancel()
		log.Fatalf("MongoDB startup ping failed: %v", err)
	}
	startupCancel()

	db := client.Database(cfg.DatabaseName)
	log.Printf("MongoDB ping succeeded database=%s", cfg.DatabaseName)

	// 3. Init layers (Repo -> Service -> Controller)
	repo := mongorepo.NewMessageRepository(db)
	indexCtx, indexCancel := context.WithTimeout(context.Background(), 30*time.Second)
	if err := repo.EnsureMessageQueryIndexes(indexCtx); err != nil {
		indexCancel()
		log.Fatalf("Failed to ensure message query indexes: %v", err)
	}
	indexCancel()
	log.Printf("MongoDB message query indexes are ready")

	rdb := redisPkg.NewRedisClient(cfg.RedisAddr)

	// 4. Connect RabbitMQ
	rabbitPkg.Connect()
	defer rabbitPkg.Close()

	conversationTenants := conversationtenant.NewHTTPResolver()
	hub := realtime.NewHub()
	hub.SetConversationTenants(conversationTenants)
	visibility := conversationtenant.NewHTTPVisibility()
	hub.SetConversationVisibility(visibility)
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

	healthHandler := func(c *gin.Context) {
		healthCtx, healthCancel := context.WithTimeout(c.Request.Context(), 3*time.Second)
		defer healthCancel()
		if err := client.Ping(healthCtx, nil); err != nil {
			log.Printf("MongoDB health check failed: %v", err)
			c.JSON(http.StatusServiceUnavailable, gin.H{
				"status":  "DOWN",
				"service": "message-service",
				"mongodb": "DOWN",
			})
			return
		}
		c.JSON(http.StatusOK, gin.H{
			"status":  "UP",
			"service": "message-service",
			"mongodb": "UP",
		})
	}
	r.GET("/health", healthHandler)
	r.GET("/actuator/health", healthHandler)

	httpController.NewMessageController(r, svc, visibility)
	presenceSvc := service.NewPresenceService(rdb)
	wsController.NewRealtimeController(r, hub, presenceSvc, membership.NewClientFromEnv(), rdb)

	// 4. Run HTTP server
	addr := fmt.Sprintf(":%s", cfg.Port)
	log.Printf("Message Service starting on port %s...", cfg.Port)
	if err := r.Run(addr); err != nil {
		log.Fatalf("Failed to start server: %v", err)
	}
}
