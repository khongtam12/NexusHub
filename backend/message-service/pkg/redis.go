package redis

import (
	"context"
	"encoding/json"

	"github.com/redis/go-redis/v9"
	"iuh.fit/message-service/internal/dto"
)

const LastMessageTopic = "conversation:last-message-topic"

func NewRedisClient(addr string) *redis.Client {
	if addr == "" {
		addr = "localhost:6379"
	}
	return redis.NewClient(&redis.Options{
		Addr: addr,
	})
}

func PublishMessageCreated(ctx context.Context, rdb *redis.Client, event dto.MessageCreateEvent) error {
	if rdb == nil {
		return nil
	}
	data, err := json.Marshal(event)
	if err != nil {
		return err
	}
	return rdb.Publish(ctx, LastMessageTopic, data).Err()
}
