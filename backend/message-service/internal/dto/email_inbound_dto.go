package dto

type SaveEmailMessagePayload struct {
	ConversationID   string                 `json:"conversationId"`
	TenantID         string                 `json:"tenantId"`
	Direction        string                 `json:"direction"`
	SenderType       string                 `json:"senderType"`
	SenderID         string                 `json:"senderId"`
	SenderName       string                 `json:"senderName"`
	MessageType      string                 `json:"messageType"`
	Content          string                 `json:"content"`
	ChannelMessageID string                 `json:"channelMessageId"`
	Payload          map[string]interface{} `json:"payload"`
}
