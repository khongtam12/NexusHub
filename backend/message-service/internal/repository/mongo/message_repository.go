package mongo

import (
	"context"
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
		return nil, false, err
	}
	defer cursor.Close(ctx)

	var messages []*domain.Message
	if err := cursor.All(ctx, &messages); err != nil {
		return nil, false, err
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

func (r *messageRepository) UpdateStatus(ctx context.Context, messageID string, status domain.DeliveryStatus) error {
	_, err := r.collection.UpdateOne(
		ctx,
		bson.M{"_id": messageID},
		bson.M{"$set": bson.M{"delivery_status": status, "updated_at": time.Now().UTC()}},
	)
	return err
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
