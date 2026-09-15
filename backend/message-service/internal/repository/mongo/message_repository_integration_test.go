//go:build integration

package mongo

import (
	"context"
	"fmt"
	"os"
	"strings"
	"testing"
	"time"

	"go.mongodb.org/mongo-driver/v2/bson"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"
)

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
