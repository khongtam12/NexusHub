//go:build integration

package mongo

import (
	"context"
	"encoding/base64"
	"errors"
	"fmt"
	"os"
	"strings"
	"testing"
	"time"

	"go.mongodb.org/mongo-driver/v2/bson"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"
	"iuh.fit/message-service/internal/domain"
)

func TestIntegration_privatePartsPreservePrimaryAndResolveAliases(t *testing.T) {
	uri := os.Getenv("MONGO_URI")
	if uri == "" {
		t.Skip("requires MONGO_URI")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	client, err := mongo.Connect(options.Client().ApplyURI(uri))
	if err != nil {
		t.Fatal(err)
	}
	defer client.Disconnect(ctx)
	db := client.Database(fmt.Sprintf("facebook_parts_it_%d", time.Now().UnixNano()))
	defer db.Drop(ctx)
	repo := NewMessageRepository(db)
	if err := repo.EnsureMessageQueryIndexes(ctx); err != nil {
		t.Fatal(err)
	}
	for _, platform := range []string{"facebook", "instagram"} {
		t.Run(platform, func(t *testing.T) { checkPrivateParts(t, ctx, repo, platform) })
	}
}

func checkPrivateParts(t *testing.T, ctx context.Context, repo domain.MessageRepository, platform string) {
	t.Helper()
	msg := &domain.Message{TenantID: "tenant", ConversationID: "conversation",
		Direction: domain.DirectionOutbound, SenderType: domain.SenderAgent}
	if err := repo.Create(ctx, msg); err != nil {
		t.Fatal(err)
	}
	first := platform + ":channel:mid-first"
	second := platform + ":channel:mid-second"
	replyMID := second
	if platform == "instagram" {
		encode := func(kind, id string) string {
			raw := base64.StdEncoding.EncodeToString([]byte(kind + ":1:thread_key:12345:67890:" + id))
			return "instagram:channel:" + strings.NewReplacer("Z", "ZA", "+", "ZB", "/", "ZC", "=", "ZD").Replace(raw)
		}
		first = encode("new_ig_dm_item", "111")
		second = encode("new_ig_dm_item", "222")
		replyMID = encode("ig_dm_item", "222")
	}
	for _, mid := range []string{first, second, second} {
		if ok, err := repo.RememberPrivatePart(ctx, msg.ID, msg.TenantID, msg.ConversationID, mid); !ok || err != nil {
			t.Fatalf("remember part: %t, %v", ok, err)
		}
	}
	for _, mid := range []string{first, second, replyMID} {
		got, err := repo.FindProviderReplyTarget(ctx, msg.TenantID, msg.ConversationID, mid)
		if err != nil || got.ID != msg.ID || got.ChannelMessageID != first || len(got.ChannelMessageAliases) != 2 {
			t.Fatalf("lookup %s: %+v, %v", mid, got, err)
		}
	}
	if _, err := repo.FindProviderReplyTarget(ctx, msg.TenantID, "wrong-conversation", replyMID); !errors.Is(err, mongo.ErrNoDocuments) {
		t.Fatalf("expected no cross-conversation match, got %v", err)
	}
	if platform == "instagram" {
		got, err := repo.FindInstagramReactionTarget(ctx, msg.TenantID, replyMID)
		if err != nil || got.ID != msg.ID {
			t.Fatalf("expected reaction to resolve to image group, got %+v, %v", got, err)
		}
		for _, scope := range [][2]string{{"wrong-tenant", replyMID}, {msg.TenantID, strings.Replace(replyMID, ":channel:", ":wrong-channel:", 1)}} {
			if _, err := repo.FindInstagramReactionTarget(ctx, scope[0], scope[1]); !errors.Is(err, mongo.ErrNoDocuments) {
				t.Fatalf("unexpected reaction result outside tenant or channel: %v", err)
			}
		}
	}
	if ok, err := repo.RememberPrivatePart(ctx, msg.ID, "wrong-tenant", msg.ConversationID, second); ok || err != nil {
		t.Fatalf("expected no cross-tenant write, got %t, %v", ok, err)
	}
}

func TestIntegration_outboxDungIndexVaTraDungTinChuaPublish(t *testing.T) {
	uri := os.Getenv("MONGO_URI")
	if uri == "" {
		t.Skip("can MONGO_URI")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	client, err := mongo.Connect(options.Client().ApplyURI(uri))
	if err != nil {
		t.Fatal(err)
	}
	defer client.Disconnect(ctx)
	db := client.Database(fmt.Sprintf("outbox_it_%d", time.Now().UnixNano()))
	defer db.Drop(ctx)

	repo := NewMessageRepository(db).(*messageRepository)
	old := time.Now().Add(-time.Hour)
	docs := []any{bson.M{"_id": "chua-publish", "created_at": old}}
	for i := 0; i < 200; i++ {
		docs = append(docs, bson.M{"_id": fmt.Sprintf("da-publish-%d", i), "created_at": old, "event_published_at": old})
	}
	if _, err := repo.collection.InsertMany(ctx, docs); err != nil {
		t.Fatal(err)
	}

	if err := repo.EnsureOutboxIndex(ctx); err != nil {
		t.Fatal(err)
	}
	if err := repo.EnsureOutboxIndex(ctx); err != nil {
		t.Fatalf("tao lai index lan hai phai vo hai: %v", err)
	}

	pending, err := repo.FindUnpublishedEvents(ctx, time.Now(), 50)
	if err != nil {
		t.Fatal(err)
	}
	if len(pending) != 1 || pending[0].ID != "chua-publish" {
		t.Fatalf("chi duoc tra ve tin chua publish, nhan duoc %d tin", len(pending))
	}

	var explain bson.M
	err = db.RunCommand(ctx, bson.D{
		{Key: "explain", Value: bson.D{
			{Key: "find", Value: "messages"},
			{Key: "filter", Value: bson.M{
				"event_published_at": bson.M{"$exists": false},
				"created_at":         bson.M{"$lt": time.Now()},
			}},
			{Key: "sort", Value: bson.D{{Key: "created_at", Value: 1}}},
			{Key: "limit", Value: 200},
		}},
		{Key: "verbosity", Value: "queryPlanner"},
	}).Decode(&explain)
	if err != nil {
		t.Fatal(err)
	}
	plan := fmt.Sprint(explain["queryPlanner"])
	if !strings.Contains(plan, OutboxIndexName) || strings.Contains(plan, "COLLSCAN") {
		t.Fatalf("truy van outbox phai dung index %s, plan: %s", OutboxIndexName, plan)
	}
}

func TestIntegration_channelMIDUniqueOnlyForNonEmptyStringsWithinTenant(t *testing.T) {
	uri := os.Getenv("MONGO_URI")
	if uri == "" {
		t.Skip("requires MONGO_URI")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	client, err := mongo.Connect(options.Client().ApplyURI(uri))
	if err != nil {
		t.Fatal(err)
	}
	defer client.Disconnect(ctx)
	db := client.Database(fmt.Sprintf("mid_index_it_%d", time.Now().UnixNano()))
	defer db.Drop(ctx)
	repo := NewMessageRepository(db).(*messageRepository)
	if err := repo.EnsureOutboxIndex(ctx); err != nil {
		t.Fatal(err)
	}
	const mid = "facebook:channel:mid"
	for _, tc := range []struct {
		name string
		doc  bson.M
	}{
		{"empty", bson.M{"channel_message_id": ""}},
		{"missing", bson.M{}},
		{"null", bson.M{"channel_message_id": nil}},
		{"numeric legacy value", bson.M{"channel_message_id": 123}},
	} {
		for i := 0; i < 2; i++ {
			tc.doc["tenant_id"] = "tenant-a"
			if _, err := repo.collection.InsertOne(ctx, tc.doc); err != nil {
				t.Fatalf("%s should not be subject to uniqueness: %v", tc.name, err)
			}
		}
	}
	for _, tenant := range []string{"tenant-a", "tenant-b"} {
		if err := repo.Create(ctx, &domain.Message{TenantID: tenant, ChannelMessageID: mid}); err != nil {
			t.Fatalf("same MID is allowed across tenants: %v", err)
		}
	}
	if err := repo.Create(ctx, &domain.Message{TenantID: "tenant-a", ChannelMessageID: mid}); !mongo.IsDuplicateKeyError(err) {
		t.Fatalf("expected same-tenant MID duplicate rejection, got %v", err)
	}
	pending := &domain.Message{TenantID: "tenant-a", ConversationID: "conv", Direction: domain.DirectionOutbound, SenderType: domain.SenderAgent}
	if err := repo.Create(ctx, pending); err != nil {
		t.Fatal(err)
	}
	if _, err := repo.RememberPrivatePart(ctx, pending.ID, "tenant-a", "conv", mid); !mongo.IsDuplicateKeyError(err) {
		t.Fatalf("expected duplicate MID to be rejected on update too, got %v", err)
	}
	saved, err := repo.FindByID(ctx, pending.ID)
	if err != nil || saved.ChannelMessageID != "" || len(saved.ChannelMessageAliases) != 0 {
		t.Fatalf("rejected update must leave primary and aliases unchanged: %+v, %v", saved, err)
	}
}
