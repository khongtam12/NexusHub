package dto

import "time"

type ConversationRealtimeEvent struct {
	Type        string         `json:"type"`
	Scope       string         `json:"scope"`
	ScopeID     string         `json:"scopeId"`
	WorkspaceID string         `json:"workspaceId,omitempty"`
	Timestamp   time.Time      `json:"timestamp"`
	Data        map[string]any `json:"data"`
}
