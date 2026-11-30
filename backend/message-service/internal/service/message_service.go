package service

import (
	"context"
	"fmt"
	"log"
	"strings"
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
	normalizeLegacyMessageTimestamps(messages)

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

func (s *messageService) FindProviderReplyTarget(ctx context.Context, tenantID, conversationID, mid string) (*domain.Message, error) {
	return s.messageRepo.FindProviderReplyTarget(ctx, tenantID, conversationID, mid)
}

func (s *messageService) FindInstagramReactionTarget(ctx context.Context, tenantID, mid string) (*domain.Message, error) {
	return s.messageRepo.FindInstagramReactionTarget(ctx, tenantID, mid)
}

func (s *messageService) RememberPrivatePart(ctx context.Context, messageID, tenantID, conversationID, mid string) (bool, error) {
	return s.messageRepo.RememberPrivatePart(ctx, messageID, tenantID, conversationID, mid)
}

func (s *messageService) FindByChannelMessageID(ctx context.Context, tenantID string, channelMessageID string) (*domain.Message, error) {
	message, err := s.messageRepo.FindByChannelMessageID(ctx, tenantID, channelMessageID)
	if err == nil {
		normalizeLegacyMessageTimestamp(message)
	}
	return message, err
}

func (s *messageService) FindByID(ctx context.Context, messageID string) (*domain.Message, error) {
	message, err := s.messageRepo.FindByID(ctx, messageID)
	if err == nil {
		normalizeLegacyMessageTimestamp(message)
	}
	return message, err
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
	// Preserve a source timestamp only when the inbound adapter actually supplied
	// one. Widget and some social-channel events do not include sent_at; keeping
	// Go's zero time here would persist year 0001 and render as 01/01 in the UI.
	preserveInboundReceivedAt := msg.Direction == domain.DirectionInbound &&
		msg.SenderType == domain.SenderCustomer &&
		!msg.SentAt.IsZero()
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
			msg.ChannelMessageID,
			msg.ConversationID,
			msg.Content,
			msg.ContentHTML,
			string(msg.SenderType),
			msg.SenderID,
			subject,
			string(msg.MessageType),
			string(msg.Direction),
			replyPtr,
			msg.Attachments,
			msg.Payload,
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
	normalizeLegacyMessageTimestamps(messages)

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

func normalizeLegacyMessageTimestamps(messages []*domain.Message) {
	for _, message := range messages {
		normalizeLegacyMessageTimestamp(message)
	}
}

func normalizeLegacyMessageTimestamp(message *domain.Message) {
	if message != nil && message.SentAt.IsZero() && !message.CreatedAt.IsZero() {
		message.SentAt = message.CreatedAt
	}
}

func (s *messageService) UpdateChannelMessageID(ctx context.Context, messageID string, channelMessageID string) error {
	if messageID == "" || channelMessageID == "" {
		return fmt.Errorf("messageID and channelMessageID are required")
	}
	return s.messageRepo.UpdateChannelMessageID(ctx, messageID, channelMessageID)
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

func (s *messageService) ToggleReaction(ctx context.Context, messageID string, reaction domain.Reaction, senderType string, source string) ([]domain.Reaction, string, error) {
	reactions, conversationID, err := s.messageRepo.ToggleReaction(ctx, messageID, reaction)
	if err != nil {
		return nil, "", err
	}

	if s.realtime != nil {
		s.realtime.BroadcastReactionUpdated(messageID, conversationID, reactions)
	}
	s.publishReactionChanged(ctx, messageID, conversationID, reaction, "toggle", reactions, senderType, source)

	return reactions, conversationID, nil
}

func (s *messageService) SetReaction(ctx context.Context, messageID string, reaction domain.Reaction, remove bool, senderType string, source string) ([]domain.Reaction, string, error) {
	reactions, conversationID, err := s.messageRepo.SetReaction(ctx, messageID, reaction, remove)
	if err != nil {
		return nil, "", err
	}

	if s.realtime != nil {
		s.realtime.BroadcastReactionUpdated(messageID, conversationID, reactions)
	}
	action := "react"
	if remove {
		action = "unreact"
	}
	s.publishReactionChanged(ctx, messageID, conversationID, reaction, action, reactions, senderType, source)

	return reactions, conversationID, nil
}

func (s *messageService) publishReactionChanged(ctx context.Context, messageID string, conversationID string, reaction domain.Reaction, action string, reactions []domain.Reaction, senderType string, source string) {
	if s.publisher == nil {
		return
	}
	if !strings.EqualFold(senderType, "AGENT") && !strings.EqualFold(source, "agent") {
		return
	}
	if action == "toggle" {
		action = "unreact"
		for _, item := range reactions {
			if item.UserID == reaction.UserID && item.Emoji == reaction.Emoji {
				action = "react"
				break
			}
		}
	}
	event := dto.MessageReactionChangedEvent{
		Type:           "message.reaction_changed",
		MessageID:      messageID,
		ConversationID: conversationID,
		UserID:         reaction.UserID,
		UserName:       reaction.UserName,
		UserAvatar:     reaction.UserAvatar,
		SenderType:     "AGENT",
		Emoji:          reaction.Emoji,
		Action:         action,
		Reactions:      reactions,
	}
	if err := s.publisher.PublishMessageReactionChanged(ctx, event); err != nil {
		log.Printf("Chua publish duoc su kien reaction messageId=%s action=%s: %v", messageID, action, err)
	}
}
