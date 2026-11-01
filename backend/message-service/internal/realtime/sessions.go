package realtime

import (
	"time"

	"github.com/gorilla/websocket"
)

const sessionRevokedCloseCode = 4001

func (c *Client) SetSessionID(sessionID string) {
	c.sessionID = sessionID
}

func (c *Client) closeForRevokedSession() {
	if c.conn == nil {
		return
	}
	deadline := time.Now().Add(writeWait)
	_ = c.conn.WriteControl(websocket.CloseMessage,
		websocket.FormatCloseMessage(sessionRevokedCloseCode, "session revoked"), deadline)
	_ = c.conn.Close()
}

func (h *Hub) trackSession(client *Client) {
	if client.sessionID == "" {
		return
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	if _, ok := h.sessions[client.sessionID]; !ok {
		h.sessions[client.sessionID] = make(map[*Client]struct{})
	}
	h.sessions[client.sessionID][client] = struct{}{}
}

func (h *Hub) untrackSession(client *Client) {
	if client.sessionID == "" {
		return
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	if clients, ok := h.sessions[client.sessionID]; ok {
		delete(clients, client)
		if len(clients) == 0 {
			delete(h.sessions, client.sessionID)
		}
	}
}

func (h *Hub) CloseSession(sessionID string) int {
	if sessionID == "" {
		return 0
	}
	h.mu.Lock()
	clients := h.sessions[sessionID]
	delete(h.sessions, sessionID)
	h.mu.Unlock()

	for client := range clients {
		client.closeForRevokedSession()
	}
	return len(clients)
}
