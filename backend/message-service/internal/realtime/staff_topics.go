package realtime

import (
	"context"
	"log"
	"strings"
)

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
