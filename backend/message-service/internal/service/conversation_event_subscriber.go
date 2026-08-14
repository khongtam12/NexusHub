package service

import (
	"context"
	"encoding/json"
	"log"

	"github.com/redis/go-redis/v9"
	"iuh.fit/message-service/internal/dto"
)

const ConversationRealtimeTopic = "conversation:realtime-topic"

type ConversationEventSubscriber struct {
	rdb      *redis.Client
	realtime *RealtimeService
}

func NewConversationEventSubscriber(rdb *redis.Client, realtime *RealtimeService) *ConversationEventSubscriber {
	return &ConversationEventSubscriber{
		rdb:      rdb,
		realtime: realtime,
	}
}

func (s *ConversationEventSubscriber) Run(ctx context.Context) {
	sub := s.rdb.Subscribe(ctx, ConversationRealtimeTopic)
	ch := sub.Channel()

	for msg := range ch {
		var event dto.ConversationRealtimeEvent
		if err := json.Unmarshal([]byte(msg.Payload), &event); err != nil {
			log.Printf("failed to unmarshal conversation realtime event: %v", err)
			continue
		}

		switch event.Type {
		case "conversation.updated", "conversation.created", "inbox.updated":
			// FE hiện đang lắng nghe payload.type = conversation.updated,
			// nên ta chuẩn hóa các event conversation/inbox sang cùng một envelope realtime.
			s.realtime.BroadcastConversationUpdated(
				event.ScopeID,
				event.WorkspaceID,
				event.Data,
			)
		default:
			continue
		}

	}
}
