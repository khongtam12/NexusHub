package realtime

import (
	"context"
	"encoding/json"
	"log"
	"strings"
)

func (h *Hub) SetConversationVisibility(check func(context.Context, string, string, string) bool) {
	h.visibility = check
}

func (c *Client) SetAuthUserID(user string) {
	c.authUserID = user
}

func (c *Client) staffEventAllowed(message []byte) bool {
	var event struct {
		Scope   string `json:"scope"`
		ScopeID string `json:"scopeId"`
		Data    struct {
			ConversationID string `json:"conversationId"`
		} `json:"data"`
	}
	if json.Unmarshal(message, &event) != nil {
		return false
	}
	if event.Scope == "conversation" && c.hub.visibility != nil {
		return c.hub.visibility(context.Background(), c.tenantID, c.authUserID, event.ScopeID)
	}
	return event.Data.ConversationID == "" || c.hub.visibility == nil ||
		c.hub.visibility(context.Background(), c.tenantID, c.authUserID, event.Data.ConversationID)
}

type ConversationTenants interface {
	TenantOf(ctx context.Context, conversationID string) (string, error)
}

func (h *Hub) SetConversationTenants(tenants ConversationTenants) {
	h.tenants = tenants
}

func (c *Client) SetTenantID(tenantID string) {
	c.tenantID = tenantID
}

func (c *Client) staffTopicAllowed(topic string) bool {
	if c.tenantID == "" {
		return false
	}
	if topic == "workspace:"+c.tenantID+":conversations" {
		return true
	}
	if strings.HasPrefix(topic, "mentions:") {
		return c.userID != "" && topic == "mentions:"+c.userID
	}

	const prefix = "conversation:"
	if !strings.HasPrefix(topic, prefix) {
		return false
	}
	conversationID := strings.TrimPrefix(topic, prefix)
	if conversationID == "" || strings.Contains(conversationID, ":") || c.hub.tenants == nil {
		return false
	}
	if c.hub.visibility != nil {
		return c.hub.visibility(context.Background(), c.tenantID, c.authUserID, conversationID)
	}
	tenantID, err := c.hub.tenants.TenantOf(context.Background(), conversationID)
	if err != nil {
		log.Printf("rejected ws subscribe: could not resolve the workspace of conversation %s: %v", conversationID, err)
		return false
	}
	return tenantID == c.tenantID
}

func (h *Hub) isSubscribed(client *Client, topic string) bool {
	h.mu.RLock()
	defer h.mu.RUnlock()
	_, ok := client.topics[topic]
	return ok
}
