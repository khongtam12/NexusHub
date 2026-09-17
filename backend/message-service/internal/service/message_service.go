package service

import (
	"context"
	"fmt"
	"log"
	"time"

	goredis "github.com/redis/go-redis/v9"
	"iuh.fit/message-service/internal/domain"
	redisPkg "iuh.fit/message-service/pkg"
)

type messageService struct {
	messageRepo domain.MessageRepository
	rdb         *goredis.Client
	realtime    *RealtimeService
	publisher   *redisPkg.MessagePublisher
}

func NewMessageService(repo domain.MessageRepository, rdb *goredis.Client, rt *RealtimeService,
	publisher *redisPkg.MessagePublisher) domain.MessageService {
	return &messageService{messageRepo: repo, rdb: rdb, realtime: rt, publisher: publisher}
}

func (s *messageService) GetConversationMessagesByContact(ctx context.Context, conversationID string, limit int, beforeID string) (*domain.MessagePage, error) {
	if limit <= 0 {
		limit = 20
	}

	messages, hasMore, err := s.messageRepo.GetByConversationID(ctx, conversationID, limit, beforeID, true)
	if err != nil {
		return nil, err
	}

	nextCursor := ""
	if hasMore && len(messages) > 0 {
		nextCursor = messages[0].ID
	}

	return &domain.MessagePage{
		Data:       messages,
		Limit:      limit,
		HasMore:    hasMore,
		NextCursor: nextCursor,
	}, nil
}

func (s *messageService) SendMessage(ctx context.Context, msg *domain.Message) (*domain.Message, error) {
	if msg.Direction == domain.DirectionOutbound && !msg.IsInternal && msg.MessageType != domain.MessageTypeEmail {
		canSend, reason, err := checkConversationChannelSendable(ctx, msg.ConversationID)
		if err != nil {
			log.Printf("Could not verify conversation channel status conversationId=%s: %v", msg.ConversationID, err)
		} else if !canSend {
			return nil, fmt.Errorf("%s", reason)
		}
	}

	if msg.DeliveryStatus == "" {
		msg.DeliveryStatus = domain.DeliveryStatusPending
	}
	if msg.CreatedAt.IsZero() {
		msg.CreatedAt = time.Now().UTC()
	}
	if msg.ChannelMessageID != "" {
		existing, err := s.messageRepo.FindByChannelMessageID(ctx, msg.TenantID, msg.ChannelMessageID)
		if err == nil {
			return existing, nil
		}
	}
	// Preserve the original email timestamp for inbound customer messages.
	// Outbound agent/bot messages should use the actual send time.
	preserveInboundReceivedAt := msg.Direction == domain.DirectionInbound &&
		msg.SenderType == domain.SenderCustomer
	preserveOutboundEmailSentAt := msg.Direction == domain.DirectionOutbound &&
		msg.MessageType == domain.MessageTypeEmail &&
		!msg.SentAt.IsZero()
	if !(preserveInboundReceivedAt || preserveOutboundEmailSentAt) {
		msg.SentAt = time.Now().UTC()
	}

	err := s.messageRepo.Create(ctx, msg)
	if err != nil {
		return nil, err
	}

	go func() {
		event := NewMessageCreateEvent(msg)

		if err := redisPkg.PublishMessageCreated(context.Background(), s.rdb, event); err != nil {
			log.Printf("Failed to publish message created event to Redis: %v", err)
		}

		if s.publisher != nil {
			if err := s.publisher.PublishMessageCreated(context.Background(), event); err != nil {
				log.Printf("Chua publish duoc su kien tin nhan %s sang RabbitMQ, outbox se phat lai: %v", msg.ID, err)
			} else if err := s.messageRepo.MarkEventPublished(context.Background(), msg.ID); err != nil {
				log.Printf("Da publish su kien tin nhan %s nhung khong danh dau duoc: %v", msg.ID, err)
			}
		} else {
			if err := s.messageRepo.MarkEventPublished(context.Background(), msg.ID); err != nil {
				log.Printf("Khong danh dau duoc su kien tin nhan %s: %v", msg.ID, err)
			}
		}
	}()

	if s.realtime != nil {
		var replyPtr *domain.Reply
		if msg.Reply.OriginalMessageID != "" {
			replyPtr = &msg.Reply
		}

		subject := ""
		if msg.Payload != nil {
			if rawSubject, ok := msg.Payload["subject"]; ok {
				if subjectValue, ok := rawSubject.(string); ok {
					subject = subjectValue
				}
			}
		}

		s.realtime.BroadcastMessageCreated(
			msg.ID,
			msg.ConversationID,
			"",
			msg.Content,
			msg.ContentHTML,
			string(msg.SenderType),
			msg.SenderID,
			subject,
			string(msg.MessageType),
			string(msg.Direction),
			replyPtr,
			msg.Attachments,
			msg.IsInternal,
			msg.MentionedAgentIDs,
		)
	}
	return msg, nil
}

func (s *messageService) GetConversationMessages(ctx context.Context, conversationID string, limit int, beforeID string) (*domain.MessagePage, error) {
	if limit <= 0 {
		limit = 20
	}

	messages, hasMore, err := s.messageRepo.GetByConversationID(ctx, conversationID, limit, beforeID, false)
	if err != nil {
		return nil, err
	}

	nextCursor := ""
	if hasMore && len(messages) > 0 {
		nextCursor = messages[0].ID
	}

	return &domain.MessagePage{
		Data:       messages,
		Limit:      limit,
		HasMore:    hasMore,
		NextCursor: nextCursor,
	}, nil
}

func (s *messageService) UpdateStatus(ctx context.Context, messageID string, status domain.DeliveryStatus) error {
	conversationID, err := s.messageRepo.UpdateStatus(ctx, messageID, status)
	if err != nil {
		return err
	}
	if s.realtime != nil && conversationID != "" {
		s.realtime.BroadcastMessageStatusUpdated(messageID, conversationID, string(status))
	}
	return nil
}

func (s *messageService) ToggleReaction(ctx context.Context, messageID string, reaction domain.Reaction) ([]domain.Reaction, string, error) {
	reactions, conversationID, err := s.messageRepo.ToggleReaction(ctx, messageID, reaction)
	if err != nil {
		return nil, "", err
	}

	if s.realtime != nil {
		s.realtime.BroadcastReactionUpdated(messageID, conversationID, reactions)
	}

	return reactions, conversationID, nil
}
