package dto

type EmailOutboundMessageSaveEvent struct {
	EventID        string `json:"eventId"`
	TenantID       string `json:"tenantId"`
	ConversationID string `json:"conversationId"`
	SenderID       string `json:"senderId"`

	ProviderMessageID   string `json:"providerMessageId"`
	MailboxConnectionID string `json:"mailboxConnectionId"`
	MailboxEmail        string `json:"mailboxEmail"`

	Subject          string `json:"subject"`
	TextBody         string `json:"textBody"`
	HTMLBody         string `json:"htmlBody"`
	References       string `json:"references"`
	InReplyTo        string `json:"inReplyTo"`
	ReplyToMessageID string `json:"replyToMessageId"`

	Attachments []EmailAttachmentDto `json:"attachments"`

	SentAt     FlexibleTime `json:"sentAt"`
	SenderType string       `json:"senderType"`
	SenderName string       `json:"senderName"`
}
