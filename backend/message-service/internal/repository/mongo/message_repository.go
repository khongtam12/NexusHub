package mongo

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"go.mongodb.org/mongo-driver/v2/bson"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"
	"iuh.fit/message-service/internal/domain"
)

type messageRepository struct {
	db         *mongo.Database
	collection *mongo.Collection
}

func NewMessageRepository(db *mongo.Database) domain.MessageRepository {
	return &messageRepository{
		db:         db,
		collection: db.Collection("messages"),
	}
}

func (r *messageRepository) Create(ctx context.Context, msg *domain.Message) error {
	if msg.ID == "" {
		msg.ID = bson.NewObjectID().Hex()
	}

	if msg.CreatedAt.IsZero() {
		msg.CreatedAt = time.Now().UTC()
	}
	msg.UpdatedAt = time.Now().UTC()
	_, err := r.collection.InsertOne(ctx, msg)
	return err
}

const OutboxIndexName = "idx_outbox_pending"
const ChannelMessageUniqueIndexName = "uq_tenant_channel_message"
const ConversationCreatedAtIndexName = "idx_conversation_created_at"

// EnsureMessageQueryIndexes creates indexes required by the customer portal and
// agent inbox history queries. Keep this separate from the outbox indexes: an
// outbox migration failure must not prevent the message history index from
// being created.
func (r *messageRepository) EnsureMessageQueryIndexes(ctx context.Context) error {
	_, err := r.collection.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys: bson.D{
			{Key: "conversation_id", Value: 1},
			{Key: "created_at", Value: -1},
		},
		Options: options.Index().SetName(ConversationCreatedAtIndexName),
	})
	if err != nil {
		return fmt.Errorf("create %s index: %w", ConversationCreatedAtIndexName, err)
	}
	_, err = r.collection.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys: bson.D{{Key: "tenant_id", Value: 1}, {Key: "conversation_id", Value: 1}, {Key: "channel_message_aliases", Value: 1}},
		Options: options.Index().SetName("idx_facebook_reply_aliases").
			SetPartialFilterExpression(bson.M{"channel_message_aliases": bson.M{"$exists": true}}),
	})
	return err
}

func (r *messageRepository) EnsureOutboxIndex(ctx context.Context) error {
	_, err := r.collection.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys:    bson.D{{Key: "event_published_at", Value: 1}, {Key: "created_at", Value: 1}},
		Options: options.Index().SetName(OutboxIndexName),
	})
	if err != nil {
		return fmt.Errorf("create %s index: %w", OutboxIndexName, err)
	}
	_, err = r.collection.Indexes().CreateOne(ctx, mongo.IndexModel{
		Keys: bson.D{{Key: "tenant_id", Value: 1}, {Key: "channel_message_id", Value: 1}},
		// Partial indexes support $gt, but not $ne. With a string comparison
		// to "" only non-empty strings enter the unique index.
		Options: options.Index().SetName(ChannelMessageUniqueIndexName).SetUnique(true).
			SetPartialFilterExpression(bson.M{"channel_message_id": bson.M{"$gt": ""}}),
	})
	if err != nil {
		return fmt.Errorf("create %s index: %w", ChannelMessageUniqueIndexName, err)
	}
	return nil
}

func (r *messageRepository) MarkEventPublished(ctx context.Context, messageID string) error {
	now := time.Now()
	_, err := r.collection.UpdateOne(ctx,
		bson.M{"_id": messageID},
		bson.M{"$set": bson.M{"event_published_at": now}})
	return err
}

func (r *messageRepository) FindUnpublishedEvents(ctx context.Context, createdBefore time.Time, limit int) ([]*domain.Message, error) {
	filter := bson.M{
		"event_published_at": bson.M{"$exists": false},
		"created_at":         bson.M{"$lt": createdBefore},
	}
	opts := options.Find().SetSort(bson.D{{Key: "created_at", Value: 1}}).SetLimit(int64(limit))
	cursor, err := r.collection.Find(ctx, filter, opts)
	if err != nil {
		return nil, err
	}
	defer cursor.Close(ctx)

	var messages []*domain.Message
	if err := cursor.All(ctx, &messages); err != nil {
		return nil, err
	}
	return messages, nil
}

func (r *messageRepository) MarkExistingEventsPublishedOnce(ctx context.Context) (int64, error) {
	migrations := r.db.Collection("service_migrations")
	_, err := migrations.InsertOne(ctx, bson.M{
		"_id":        "outbox_backfill_v1",
		"applied_at": time.Now(),
	})
	if err != nil {
		if mongo.IsDuplicateKeyError(err) {
			return 0, nil
		}
		return 0, err
	}

	now := time.Now()
	result, err := r.collection.UpdateMany(ctx,
		bson.M{"event_published_at": bson.M{"$exists": false}},
		bson.M{"$set": bson.M{"event_published_at": now}})
	if err != nil {
		return 0, err
	}
	return result.ModifiedCount, nil
}

func (r *messageRepository) FindByChannelMessageID(ctx context.Context, tenantID string, channelMessageID string) (*domain.Message, error) {
	var message domain.Message
	err := r.collection.FindOne(ctx, bson.M{
		"tenant_id":          tenantID,
		"channel_message_id": channelMessageID,
	}).Decode(&message)
	if err != nil {
		return nil, err
	}
	return &message, nil
}

func (r *messageRepository) FindProviderReplyTarget(ctx context.Context, tenantID, conversationID, mid string) (*domain.Message, error) {
	return r.findProviderTarget(ctx, tenantID, &conversationID, mid)
}

func (r *messageRepository) FindInstagramReactionTarget(ctx context.Context, tenantID, mid string) (*domain.Message, error) {
	// Reactions carry a channel-qualified MID, but no NexusHub conversation ID.
	if tenantID == "" || !strings.HasPrefix(mid, "instagram:") {
		return nil, mongo.ErrNoDocuments
	}
	return r.findProviderTarget(ctx, tenantID, nil, mid)
}

func (r *messageRepository) findProviderTarget(ctx context.Context, tenantID string, conversationID *string, mid string) (*domain.Message, error) {
	original, err := r.findProviderReplyTarget(ctx, tenantID, conversationID, mid)
	if errors.Is(err, mongo.ErrNoDocuments) {
		if alternative := domain.InstagramReplyMIDAlternative(mid); alternative != "" {
			return r.findProviderReplyTarget(ctx, tenantID, conversationID, alternative)
		}
	}
	return original, err
}

func (r *messageRepository) findProviderReplyTarget(ctx context.Context, tenantID string, conversationID *string, mid string) (*domain.Message, error) {
	var message domain.Message
	filter := bson.M{
		"tenant_id":   tenantID,
		"is_internal": bson.M{"$ne": true}, "direction": bson.M{"$ne": domain.DirectionInternal},
		"$or": bson.A{
			bson.M{"channel_message_id": mid},
			bson.M{"channel_message_aliases": bson.M{"$eq": mid, "$exists": true}},
		},
	}
	if conversationID != nil {
		filter["conversation_id"] = *conversationID
	}
	err := r.collection.FindOne(ctx, filter).Decode(&message)
	if err != nil {
		return nil, err
	}
	return &message, nil
}

func (r *messageRepository) RememberPrivatePart(ctx context.Context, messageID, tenantID, conversationID, mid string) (bool, error) {
	result, err := r.collection.UpdateOne(ctx, bson.M{
		"_id": messageID, "tenant_id": tenantID, "conversation_id": conversationID,
		"direction": domain.DirectionOutbound, "sender_type": domain.SenderAgent, "is_internal": false,
	}, mongo.Pipeline{bson.D{{Key: "$set", Value: bson.M{
		"channel_message_aliases": bson.M{"$setUnion": bson.A{
			bson.M{"$ifNull": bson.A{"$channel_message_aliases", bson.A{}}},
			bson.M{"$literal": bson.A{mid}},
		}},
		"channel_message_id": bson.M{"$cond": bson.A{
			bson.M{"$eq": bson.A{bson.M{"$ifNull": bson.A{"$channel_message_id", ""}}, ""}},
			bson.M{"$literal": mid}, "$channel_message_id",
		}},
	}}}})
	return err == nil && result.MatchedCount == 1, err
}

func (r *messageRepository) FindByID(ctx context.Context, messageID string) (*domain.Message, error) {
	var message domain.Message
	err := r.collection.FindOne(ctx, bson.M{"_id": messageID}).Decode(&message)
	if err != nil {
		return nil, err
	}
	return &message, nil
}

func (r *messageRepository) GetByConversationID(ctx context.Context, conversationID string, limit int, beforeID string, excludeInternal bool) ([]*domain.Message, bool, error) {
	filter := bson.M{"conversation_id": conversationID}

	if excludeInternal {
		filter["is_internal"] = bson.M{"$ne": true}
	}

	if beforeID != "" {
		var refMsg domain.Message
		err := r.collection.FindOne(ctx, bson.M{"_id": beforeID}).Decode(&refMsg)
		if err == nil {
			filter["created_at"] = bson.M{"$lt": refMsg.CreatedAt}
		}
	}

	opts := options.Find().
		SetSort(bson.D{{Key: "created_at", Value: -1}}).
		SetLimit(int64(limit + 1))

	cursor, err := r.collection.Find(ctx, filter, opts)
	if err != nil {
		return nil, false, fmt.Errorf("find messages for conversation %s: %w", conversationID, err)
	}
	defer cursor.Close(ctx)

	var messages []*domain.Message
	if err := cursor.All(ctx, &messages); err != nil {
		return nil, false, fmt.Errorf("decode messages for conversation %s: %w", conversationID, err)
	}

	hasMore := false
	if len(messages) > limit {
		hasMore = true
		messages = messages[:limit]
	}

	for i, j := 0, len(messages)-1; i < j; i, j = i+1, j-1 {
		messages[i], messages[j] = messages[j], messages[i]
	}

	return messages, hasMore, nil
}

func (r *messageRepository) UpdateChannelMessageID(ctx context.Context, messageID string, channelMessageID string) error {
	_, err := r.collection.UpdateOne(ctx,
		bson.M{"_id": messageID},
		bson.M{"$set": bson.M{
			"channel_message_id": channelMessageID,
			"updated_at":         time.Now().UTC(),
		}})
	return err
}

func (r *messageRepository) UpdateStatus(ctx context.Context, messageID string, status domain.DeliveryStatus) (string, error) {
	opts := options.FindOneAndUpdate().
		SetReturnDocument(options.After).
		SetProjection(bson.M{"conversation_id": 1})
	var updated struct {
		ConversationID string `bson:"conversation_id"`
	}
	err := r.collection.FindOneAndUpdate(ctx,
		bson.M{"_id": messageID},
		bson.M{"$set": bson.M{"delivery_status": status, "updated_at": time.Now().UTC()}},
		opts).Decode(&updated)
	if errors.Is(err, mongo.ErrNoDocuments) {
		return "", nil
	}
	if err != nil {
		return "", err
	}
	return updated.ConversationID, nil
}

func (r *messageRepository) ToggleReaction(ctx context.Context, messageID string, reaction domain.Reaction) ([]domain.Reaction, string, error) {
	var msg domain.Message
	err := r.collection.FindOne(ctx, bson.M{"_id": messageID}).Decode(&msg)
	if err != nil {
		return nil, "", err
	}

	hasReacted := false
	for _, item := range msg.Reactions {
		if item.UserID == reaction.UserID && item.Emoji == reaction.Emoji {
			hasReacted = true
			break
		}
	}

	var update bson.M
	if hasReacted {
		update = bson.M{
			"$pull": bson.M{
				"reactions": bson.M{
					"user_id": reaction.UserID,
					"emoji":   reaction.Emoji,
				},
			},
		}
	} else {
		update = bson.M{
			"$push": bson.M{
				"reactions": reaction,
			},
		}
	}

	opts := options.FindOneAndUpdate().SetReturnDocument(options.After)
	var updatedMsg domain.Message
	err = r.collection.FindOneAndUpdate(ctx, bson.M{"_id": messageID}, update, opts).Decode(&updatedMsg)
	if err != nil {
		return nil, "", err
	}

	return updatedMsg.Reactions, updatedMsg.ConversationID, nil
}

func (r *messageRepository) SetReaction(ctx context.Context, messageID string, reaction domain.Reaction, remove bool) ([]domain.Reaction, string, error) {
	var msg domain.Message
	err := r.collection.FindOne(ctx, bson.M{"_id": messageID}).Decode(&msg)
	if err != nil {
		return nil, "", err
	}

	pullUpdate := bson.M{
		"$pull": bson.M{
			"reactions": bson.M{
				"user_id": reaction.UserID,
			},
		},
	}
	if _, err := r.collection.UpdateOne(ctx, bson.M{"_id": messageID}, pullUpdate); err != nil {
		return nil, "", err
	}

	update := bson.M{"$set": bson.M{"updated_at": time.Now().UTC()}}
	if !remove {
		update["$push"] = bson.M{"reactions": reaction}
	}

	opts := options.FindOneAndUpdate().SetReturnDocument(options.After)
	var updatedMsg domain.Message
	err = r.collection.FindOneAndUpdate(ctx, bson.M{"_id": messageID}, update, opts).Decode(&updatedMsg)
	if err != nil {
		return nil, "", err
	}

	return updatedMsg.Reactions, updatedMsg.ConversationID, nil
}
