package service

import (
	"context"
	"time"

	"iuh.fit/message-service/internal/domain"
)

type messageService struct {
	messageRepo domain.MessageRepository
}

func NewMessageService(repo domain.MessageRepository) domain.MessageService {
	return &messageService{messageRepo: repo}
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
