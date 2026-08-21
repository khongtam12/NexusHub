package service

import (
	"context"
	"fmt"
	"time"

	"github.com/redis/go-redis/v9"
)

const (
	onlineTTL = 70 * time.Second
)

type PresenceService struct {
	rdb *redis.Client
}

func NewPresenceService(rdb *redis.Client) *PresenceService {
	return &PresenceService{rdb: rdb}
}

func (s *PresenceService) onlineKey(userID string) string {
	return fmt.Sprintf("presence:user:%s:online", userID)

}

func (s *PresenceService) statusKey(userID string) string {
	return fmt.Sprintf("presence:user:%s:status", userID)
}

func (s *PresenceService) manualAwayKey(userID string) string {
	return fmt.Sprintf("presence:user:%s:manual-away", userID)
}

func (s *PresenceService) MarkWsOnline(ctx context.Context, userId string) error {
	exists, err := s.rdb.Exists(ctx, s.manualAwayKey(userId)).Result()
	fmt.Println("user", userId, "exists", exists)
	if err != nil {
		return err
	}
	if exists == 1 {
		return nil
	}
	// Cập nhật song song cả key :online và key :status bằng Pipeline
	pipe := s.rdb.Pipeline()
	pipe.Set(ctx, s.onlineKey(userId), "1", onlineTTL)
	pipe.Set(ctx, s.statusKey(userId), "ONLINE", onlineTTL)
	_, err = pipe.Exec(ctx)
	return err
}
func (s *PresenceService) RefreshWsOnline(ctx context.Context, userID string) error {
	return s.MarkWsOnline(ctx, userID)
}

func (s *PresenceService) ClearWsOnline(ctx context.Context, userId string) error {
	exists, err := s.rdb.Exists(ctx, s.manualAwayKey(userId)).Result()
	if err != nil {
		return err
	}
	if exists == 1 {
		return nil
	}
	pipe := s.rdb.Pipeline()
	pipe.Del(ctx, s.onlineKey(userId))
	pipe.Del(ctx, s.statusKey(userId))
	_, err = pipe.Exec(ctx)
	return err
}

func (s *PresenceService) SetManualAway(ctx context.Context, userID string) error {
	pipe := s.rdb.Pipeline()
	pipe.Set(ctx, s.manualAwayKey(userID), "1", 0)
	pipe.Set(ctx, s.statusKey(userID), "AWAY", 0)
	_, err := pipe.Exec(ctx)
	return err
}

func (s *PresenceService) ClearManualAway(ctx context.Context, userID string) error {
	pipe := s.rdb.Pipeline()
	pipe.Del(ctx, s.manualAwayKey(userID))
	pipe.Set(ctx, s.statusKey(userID), "ONLINE", onlineTTL)
	_, err := pipe.Exec(ctx)
	return err
}
