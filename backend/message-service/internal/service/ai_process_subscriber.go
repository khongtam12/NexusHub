package service

import (
	"context"
	"encoding/json"
	"log"
	"strings"

	"github.com/redis/go-redis/v9"
)

type AIProcessSubscriber struct {
	rdb      *redis.Client
	realtime *RealtimeService
}

func NewAIProcessSubscriber(rdb *redis.Client, realtime *RealtimeService) *AIProcessSubscriber {
	return &AIProcessSubscriber{
		rdb:      rdb,
		realtime: realtime,
	}
}

func (s *AIProcessSubscriber) Run(ctx context.Context) {
	// PSubscribe lắng nghe tất cả các kênh có pattern ai:process:*
	sub := s.rdb.PSubscribe(ctx, "ai:process:*")
	ch := sub.Channel()
	log.Printf("AI Process Redis Subscriber is running...")

	for msg := range ch {
		// msg.Channel dạng: "ai:process:<conversation_id>"
		parts := strings.Split(msg.Channel, ":")
		if len(parts) < 3 {
			continue
		}
		conversationID := parts[2]

		var payload map[string]any
		if err := json.Unmarshal([]byte(msg.Payload), &payload); err != nil {
			log.Printf("Failed to unmarshal ai process event payload: %v", err)
			continue
		}

		s.realtime.BroadcastAIProcessEvent(conversationID, payload)
	}
}
