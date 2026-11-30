package consumer

import (
	"context"
	"encoding/base64"
	"errors"
	"strings"
	"testing"

	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
)

type inboundReplyService struct {
	domain.MessageService
	lookup func(context.Context, string, string, string) (*domain.Message, error)
	save   func(context.Context, *domain.Message) (*domain.Message, error)
}

func (s inboundReplyService) FindProviderReplyTarget(ctx context.Context, tenant, conversation, mid string) (*domain.Message, error) {
	return s.lookup(ctx, tenant, conversation, mid)
}

func (s inboundReplyService) SendMessage(ctx context.Context, msg *domain.Message) (*domain.Message, error) {
	return s.save(ctx, msg)
}

func TestInboundInstagramReplyQuotesSecondImageOnlyInSameChannel(t *testing.T) {
	const key = "instagramReplyToChannelMessageId"
	const second = "instagram:channel:second"
	for _, target := range []string{second, "instagram:another:second", "facebook:channel:second"} {
		var saved *domain.Message
		c := NewInboundMessageConsumer(inboundReplyService{
			lookup: func(_ context.Context, tenant, conversation, mid string) (*domain.Message, error) {
				if tenant != "tenant" || conversation != "conv" || mid != second || mid != target {
					t.Fatal("unexpected quote lookup scope")
				}
				return &domain.Message{ID: "original", TenantID: tenant, ConversationID: conversation,
					ChannelMessageID: "instagram:channel:first", ChannelMessageAliases: []string{second}}, nil
			},
			save: func(_ context.Context, msg *domain.Message) (*domain.Message, error) {
				saved = msg
				return msg, nil
			},
		})
		err := c.saveInboundMessage(context.Background(), &dto.SendMessageRequest{
			TenantID: "tenant", ConversationID: "conv", ChannelMessageID: "instagram:channel:incoming",
			Direction: domain.DirectionInbound, SenderType: domain.SenderCustomer, Content: "hello",
			Payload: map[string]any{key: target},
		})
		if err != nil || saved == nil || saved.Content != "hello" ||
			(saved.Reply.OriginalMessageID == "original") != (target == second) {
			t.Fatalf("unexpected stored reply for %q: %+v, %v", target, saved, err)
		}
	}
}

func TestInboundInstagramReplyAcceptsEquivalentInstagramMID(t *testing.T) {
	encode := func(kind, id string) string {
		raw := base64.StdEncoding.EncodeToString([]byte(kind + ":1:thread_key:12345:67890:" + id))
		return "instagram:channel:" + strings.NewReplacer("Z", "ZA", "+", "ZB", "/", "ZC", "=", "ZD").Replace(raw)
	}
	for _, tc := range []struct {
		alias string
		quote bool
	}{
		{encode("new_ig_dm_item", "222"), true},
		{encode("new_ig_dm_item", "333"), false},
	} {
		target := encode("ig_dm_item", "222")
		svc := inboundReplyService{
			lookup: func(_ context.Context, _, _, mid string) (*domain.Message, error) {
				if mid != target {
					t.Fatal("lookup must begin with the webhook reference")
				}
				return &domain.Message{ID: "original", TenantID: "tenant", ConversationID: "conv",
					ChannelMessageID: encode("new_ig_dm_item", "111"), ChannelMessageAliases: []string{tc.alias}}, nil
			},
			save: func(_ context.Context, msg *domain.Message) (*domain.Message, error) {
				if (msg.Reply.OriginalMessageID == "original") != tc.quote {
					t.Fatal("unexpected quote")
				}
				return msg, nil
			},
		}
		if err := NewInboundMessageConsumer(svc).saveInboundMessage(context.Background(), &dto.SendMessageRequest{
			TenantID: "tenant", ConversationID: "conv", ChannelMessageID: "instagram:channel:incoming",
			Direction: domain.DirectionInbound, SenderType: domain.SenderCustomer, Content: "hello",
			Payload: map[string]any{"instagramReplyToChannelMessageId": target},
		}); err != nil {
			t.Fatal(err)
		}
	}
}

func TestInboundFacebookReplySavesMessageWithOrWithoutQuote(t *testing.T) {
	const target = "facebook:channel:mid-original"
	const secondMID = "facebook:channel:mid-second"
	original := domain.Message{ID: "original", TenantID: "team", ConversationID: "conv",
		ChannelMessageID: target, Direction: domain.DirectionOutbound, MessageType: domain.MessageTypeMedia,
		ChannelMessageAliases: []string{target, secondMID},
		Attachments:           []domain.Attachment{{ID: "attachment"}}}
	otherConversation := original
	otherConversation.ConversationID = "other"
	otherTenant := original
	otherTenant.TenantID = "other"
	internal := original
	internal.IsInternal = true
	tests := []struct {
		name      string
		original  *domain.Message
		wantQuote bool
		lookupErr error
		saveErr   error
		targetMID string
	}{
		{name: "same conversation", original: &original, wantQuote: true},
		{name: "reply to second image", original: &original, wantQuote: true, targetMID: secondMID},
		{name: "reply to unknown part", original: &original, targetMID: "facebook:channel:mid-missing"},
		{name: "missing original", lookupErr: errors.New("not found")},
		{name: "lookup timeout", lookupErr: context.DeadlineExceeded},
		{name: "write failure still returned for queue retry", saveErr: errors.New("write unavailable")},
		{name: "other conversation", original: &otherConversation, targetMID: secondMID},
		{name: "other workspace", original: &otherTenant, targetMID: secondMID},
		{name: "internal note", original: &internal, targetMID: secondMID},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			var saved *domain.Message
			requestedMID := tc.targetMID
			if requestedMID == "" {
				requestedMID = target
			}
			svc := inboundReplyService{
				lookup: func(ctx context.Context, tenant, conversation, mid string) (*domain.Message, error) {
					if _, ok := ctx.Deadline(); !ok || tenant != "team" || conversation != "conv" || mid != requestedMID {
						t.Fatal("expected a bounded lookup scoped to the tenant, conversation and MID")
					}
					return tc.original, tc.lookupErr
				},
				save: func(ctx context.Context, msg *domain.Message) (*domain.Message, error) {
					if ctx.Err() != nil {
						t.Fatal("enrichment must not cancel the message write")
					}
					saved = msg
					return msg, tc.saveErr
				},
			}
			request := &dto.SendMessageRequest{TenantID: "team", ConversationID: "conv", Content: "reply text",
				ChannelMessageID: "facebook:channel:incoming",
				Direction:        domain.DirectionInbound, SenderType: domain.SenderCustomer,
				Payload: map[string]any{"facebookReplyToChannelMessageId": requestedMID}}
			err := NewInboundMessageConsumer(svc).saveInboundMessage(context.Background(), request)
			if !errors.Is(err, tc.saveErr) || saved == nil ||
				saved.Content != "reply text" || saved.Payload["facebookReplyToChannelMessageId"] != requestedMID {
				t.Fatalf("message or Facebook reference was not preserved, error=%v", err)
			}
			if tc.wantQuote {
				if saved.Reply.OriginalMessageID != original.ID || len(saved.Reply.Attachments) != 1 {
					t.Fatal("expected the original message quote")
				}
			} else if saved.Reply.OriginalMessageID != "" {
				t.Fatal("unexpected quote")
			}
		})
	}
}

// channel-service is the trusted source on this path: it writes the v2 object itself and publishes through
// its outbox, so inbound media keys are saved without an upload token and without a public file URL.
func TestInboundMessageKeepsPrivateStorageKeyWithoutUploadToken(t *testing.T) {
	key := "chat/attachments/v2/tenant/123e4567-e89b-12d3-a456-426614174000_photo.jpg"
	var saved *domain.Message
	c := NewInboundMessageConsumer(inboundReplyService{
		save: func(_ context.Context, msg *domain.Message) (*domain.Message, error) {
			saved = msg
			return msg, nil
		},
	})
	err := c.saveInboundMessage(context.Background(), &dto.SendMessageRequest{
		TenantID: "tenant", ConversationID: "conv", ChannelMessageID: "telegram:channel:1",
		Direction: domain.DirectionInbound, SenderType: domain.SenderCustomer, MessageType: domain.MessageTypeMedia,
		Attachments: []domain.Attachment{{StorageKey: key, MimeType: "image/jpeg", FileName: "photo.jpg"}},
	})
	if err != nil || saved == nil || len(saved.Attachments) != 1 ||
		saved.Attachments[0].StorageKey != key || saved.Attachments[0].FileURL != "" {
		t.Fatalf("unexpected stored attachment: %+v, %v", saved, err)
	}
}
