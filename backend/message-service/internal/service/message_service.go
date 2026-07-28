package service

import (
	"context"
	"time"

	goredis "github.com/redis/go-redis/v9"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	redisPkg "iuh.fit/message-service/pkg"
)

type messageService struct {
	messageRepo domain.MessageRepository
	rdb         *goredis.Client
	realtime    *RealtimeService
}

func NewMessageService(repo domain.MessageRepository, rdb *goredis.Client, rt *RealtimeService) domain.MessageService {
	return &messageService{messageRepo: repo, rdb: rdb, realtime: rt}
}

func (s *messageService) SendMessage(ctx context.Context, msg *domain.Message) (*domain.Message, error) {
	if msg.DeliveryStatus == "" {
		msg.DeliveryStatus = domain.DeliveryStatusPending
	}
	if msg.CreatedAt.IsZero() {
		msg.CreatedAt = time.Now()
	}
	msg.SentAt = time.Now()

	err := s.messageRepo.Create(ctx, msg)
	if err != nil {
		return nil, err
	}

	go func() {
		event := dto.MessageCreateEvent{
			ConversationID: msg.ConversationID,
			Content:        msg.Content,
			SenderType:     string(msg.SenderType),
			SentAt:         msg.SentAt,
		}
		_ = redisPkg.PublishMessageCreated(context.Background(), s.rdb, event)
	}()

	if s.realtime != nil {
		s.realtime.BroadcastMessageCreated(
			msg.ID,
			msg.ConversationID,
			"",
			msg.Content,
			string(msg.SenderType),
		)
	}
	return msg, nil
}

func (s *messageService) GetConversationMessages(ctx context.Context, conversationID string, limit int, page int) ([]*domain.Message, error) {
	if limit <= 0 {
		limit = 20
	}
	if page <= 0 {
		page = 1
	}
	return s.messageRepo.GetByConversationID(ctx, conversationID, limit, page)
}

func (s *messageService) UpdateStatus(ctx context.Context, messageID string, status domain.DeliveryStatus) error {
	return s.messageRepo.UpdateStatus(ctx, messageID, status)
}
