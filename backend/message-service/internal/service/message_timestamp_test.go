package service

import (
	"testing"
	"time"

	"iuh.fit/message-service/internal/domain"
)

func TestNormalizeLegacyMessageTimestampUsesCreatedAtForZeroSentAt(t *testing.T) {
	createdAt := time.Date(2026, time.November, 8, 2, 54, 36, 0, time.UTC)
	message := &domain.Message{CreatedAt: createdAt}

	normalizeLegacyMessageTimestamp(message)

	if !message.SentAt.Equal(createdAt) {
		t.Fatalf("expected sent_at %s, got %s", createdAt, message.SentAt)
	}
}

func TestNormalizeLegacyMessageTimestampPreservesSourceTimestamp(t *testing.T) {
	createdAt := time.Date(2026, time.November, 8, 2, 54, 36, 0, time.UTC)
	sentAt := createdAt.Add(-5 * time.Minute)
	message := &domain.Message{CreatedAt: createdAt, SentAt: sentAt}

	normalizeLegacyMessageTimestamp(message)

	if !message.SentAt.Equal(sentAt) {
		t.Fatalf("expected original sent_at %s, got %s", sentAt, message.SentAt)
	}
}
