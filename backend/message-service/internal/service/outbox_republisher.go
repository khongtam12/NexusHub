package service

import (
	"context"
	"log"
	"time"

	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	redisPkg "iuh.fit/message-service/pkg"
)

type OutboxRepublisher struct {
	repo      domain.MessageRepository
	publisher *redisPkg.MessagePublisher

	grace time.Duration

	interval time.Duration

	batchSize int
}

func NewOutboxRepublisher(repo domain.MessageRepository, publisher *redisPkg.MessagePublisher) *OutboxRepublisher {
	return &OutboxRepublisher{
		repo:      repo,
		publisher: publisher,
		grace:     30 * time.Second,
		interval:  60 * time.Second,
		batchSize: 200,
	}
}

func (o *OutboxRepublisher) Run(ctx context.Context) {
	if o == nil || o.publisher == nil {
		return
	}

	if err := o.repo.EnsureOutboxIndex(ctx); err != nil {
		log.Printf("Outbox: khong tao duoc index cho truy van outbox (van chay tiep): %v", err)
	} else {
		log.Print("Outbox: indexes are ready")
	}

	if marked, err := o.repo.MarkExistingEventsPublishedOnce(ctx); err != nil {
		log.Printf("Outbox: khong danh dau duoc tin nhan cu, tam dung republisher de tranh phat lai ca lich su: %v", err)
		return
	} else if marked > 0 {
		log.Printf("Outbox: da danh dau %d tin nhan co san la da publish (chuyen doi mot lan)", marked)
	}

	ticker := time.NewTicker(o.interval)
	defer ticker.Stop()

	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			o.republishOnce(ctx)
		}
	}
}

func (o *OutboxRepublisher) republishOnce(ctx context.Context) {
	messages, err := o.repo.FindUnpublishedEvents(ctx, time.Now().Add(-o.grace), o.batchSize)
	if err != nil {
		log.Printf("Outbox: khong doc duoc danh sach su kien chua publish: %v", err)
		return
	}
	if len(messages) == 0 {
		return
	}

	published := 0
	for _, msg := range messages {
		event := NewMessageCreateEvent(msg)
		if err := o.publisher.PublishMessageCreated(ctx, event); err != nil {
			log.Printf("Outbox: van chua phat lai duoc su kien cua tin nhan %s: %v", msg.ID, err)
			break
		}
		if err := o.repo.MarkEventPublished(ctx, msg.ID); err != nil {
			log.Printf("Outbox: da phat lai su kien cua tin nhan %s nhung khong danh dau duoc: %v", msg.ID, err)
		}
		published++
	}

	if published > 0 {
		log.Printf("Outbox: da phat lai %d/%d su kien tin nhan bi ket lai", published, len(messages))
	}
}

func NewMessageCreateEvent(msg *domain.Message) dto.MessageCreateEvent {
	subject := ""
	if msg.Payload != nil {
		if rawSubject, ok := msg.Payload["subject"]; ok {
			if subjectValue, ok := rawSubject.(string); ok {
				subject = subjectValue
			}
		}
	}

	event := dto.MessageCreateEvent{
		MessageID:         msg.ID,
		ConversationID:    msg.ConversationID,
		TenantID:          msg.TenantID,
		Content:           msg.Content,
		ContentHTML:       msg.ContentHTML,
		Subject:           subject,
		SenderType:        string(msg.SenderType),
		SenderID:          msg.SenderID,
		SentAt:            msg.SentAt,
		IsInternal:        msg.IsInternal,
		MentionedAgentIDs: msg.MentionedAgentIDs,
		ID:                msg.ID,
		MessageType:       string(msg.MessageType),
		Direction:         string(msg.Direction),
		AttachmentCount:   len(msg.Attachments),
		Attachments:       msg.Attachments,
		Payload:           msg.Payload,
	}
	if msg.Reply.OriginalMessageID != "" {
		event.Reply = &msg.Reply
	}
	return event
}
