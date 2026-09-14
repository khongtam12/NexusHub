package dto

import (
	"bytes"
	"encoding/json"
	"fmt"
	"strconv"
	"time"
)

// FlexibleTime accepts the timestamp formats emitted by Java/Jackson and by
// the email adapters: ISO-8601 strings, epoch seconds/milliseconds, and the
// [seconds, nanos] array form used by some Java time serializers.
type FlexibleTime struct {
	time.Time
}

func (t *FlexibleTime) UnmarshalJSON(data []byte) error {
	data = bytes.TrimSpace(data)
	if bytes.Equal(data, []byte("null")) {
		t.Time = time.Time{}
		return nil
	}

	if len(data) > 0 && data[0] == '"' {
		var value string
		if err := json.Unmarshal(data, &value); err != nil {
			return err
		}
		parsed, err := time.Parse(time.RFC3339Nano, value)
		if err != nil {
			return fmt.Errorf("parse timestamp string: %w", err)
		}
		t.Time = parsed
		return nil
	}

	if len(data) > 0 && data[0] == '[' {
		var values []json.Number
		if err := json.Unmarshal(data, &values); err != nil {
			return fmt.Errorf("parse timestamp array: %w", err)
		}
		if len(values) < 1 {
			return fmt.Errorf("timestamp array is empty")
		}
		seconds, err := values[0].Int64()
		if err != nil {
			return fmt.Errorf("parse timestamp seconds: %w", err)
		}
		nanos := int64(0)
		if len(values) > 1 {
			nanos, err = values[1].Int64()
			if err != nil {
				return fmt.Errorf("parse timestamp nanos: %w", err)
			}
		}
		t.Time = time.Unix(seconds, nanos).UTC()
		return nil
	}

	value, err := strconv.ParseFloat(string(data), 64)
	if err != nil {
		return fmt.Errorf("parse numeric timestamp: %w", err)
	}
	if value > 1_000_000_000_000 {
		value /= 1000
	}
	seconds := int64(value)
	nanos := int64((value - float64(seconds)) * 1_000_000_000)
	t.Time = time.Unix(seconds, nanos).UTC()
	return nil
}

type EmailAttachmentPayload struct {
	FileName   string `json:"fileName"`
	MimeType   string `json:"mimeType"`
	FileSize   int64  `json:"fileSize"`
	FileURL    string `json:"fileUrl"`
	StorageKey string `json:"storageKey"`

	ContentID   string `json:"contentId"`
	Disposition string `json:"disposition"`
	Inline      bool   `json:"inline"`
}

type SaveEmailMessagePayload struct {
	ConversationID string       `json:"conversationId"`
	TenantID       string       `json:"tenantId"`
	Direction      string       `json:"direction"`
	SenderType     string       `json:"senderType"`
	SenderID       string       `json:"senderId"`
	SenderName     string       `json:"senderName"`
	MessageType    string       `json:"messageType"`
	ReceivedAt     FlexibleTime `json:"receivedAt"`
	Content        string       `json:"content"`
	ContentHTML    string       `json:"contentHtml"`

	ChannelMessageID   string `json:"channelMessageId"`
	RawEmailStorageKey string `json:"rawEmailStorageKey"`
	RawEmailURL        string `json:"rawEmailUrl"`

	Attachments []EmailAttachmentPayload `json:"attachments"`
	Payload     map[string]interface{}   `json:"payload"`
}
