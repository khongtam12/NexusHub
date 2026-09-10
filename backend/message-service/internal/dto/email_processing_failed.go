package dto

type EmailProcessingFailedEvent struct {
	EventID        string   `json:"eventId"`
	TenantID       string   `json:"tenantId"`
	MailboxEmail   string   `json:"mailboxEmail"`
	MessageID      string   `json:"messageId"`
	ConversationID string   `json:"conversationId"`
	Source         string   `json:"source"`
	Reason         string   `json:"reason"`
	StorageKeys    []string `json:"storageKeys"`
	OccurredAt     string   `json:"occurredAt"`
}
