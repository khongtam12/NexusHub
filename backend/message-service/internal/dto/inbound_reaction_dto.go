package dto

type InboundReactionChangedEvent struct {
	TenantID               string `json:"tenant_id"`
	TargetChannelMessageID string `json:"target_channel_message_id"`
	UserID                 string `json:"user_id"`
	UserName               string `json:"user_name"`
	UserAvatar             string `json:"user_avatar"`
	Emoji                  string `json:"emoji"`
	Action                 string `json:"action"`
}
