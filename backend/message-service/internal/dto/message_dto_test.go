package dto

import (
	"testing"
	"time"
)

func TestSendMessageRequestToDomainPreservesSentAt(t *testing.T) {
	sentAt := time.Date(2026, time.November, 8, 2, 54, 36, 0, time.UTC)
	request := SendMessageRequest{SentAt: sentAt}

	message := request.ToDomain()

	if !message.SentAt.Equal(sentAt) {
		t.Fatalf("expected sent_at %s, got %s", sentAt, message.SentAt)
	}
}
