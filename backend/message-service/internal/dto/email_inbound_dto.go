package dto

import "time"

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
	ConversationID string    `json:"conversationId"`
	TenantID       string    `json:"tenantId"`
	Direction      string    `json:"direction"`
	SenderType     string    `json:"senderType"`
	SenderID       string    `json:"senderId"`
	SenderName     string    `json:"senderName"`
	MessageType    string    `json:"messageType"`
	ReceivedAt     time.Time `json:"receivedAt"`
	Content        string    `json:"content"`
	ContentHTML    string    `json:"contentHtml"`

	ChannelMessageID   string `json:"channelMessageId"`
	RawEmailStorageKey string `json:"rawEmailStorageKey"`
	RawEmailURL        string `json:"rawEmailUrl"`

	Attachments []EmailAttachmentPayload `json:"attachments"`
	Payload     map[string]interface{}   `json:"payload"`
}
