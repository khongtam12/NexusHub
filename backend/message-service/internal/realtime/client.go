package realtime

import (
	"context"
	"encoding/json"
	"log"
	"net/http"
	"strings"
	"time"

	"github.com/gorilla/websocket"
)

type PresenceManager interface {
	MarkWsOnline(ctx context.Context, userID string) error
	RefreshWsOnline(ctx context.Context, userID string) error
	ClearWsOnline(ctx context.Context, userID string) error
}

type Client struct {
	authUserID string
	hub        *Hub
	conn       *websocket.Conn
	send       chan []byte
	topics     map[string]struct{}
	userID     string
	presence   PresenceManager

	sessionID string
	tenantID  string

	guest             bool
	guestTopic        string
	allowedGuestTopic string
	guestValid        func() bool
}

const (
	writeWait      = 10 * time.Second
	pongWait       = 60 * time.Second
	pingPeriod     = (pongWait * 9) / 10
	maxMessageSize = 1024 * 8
)

var upgrader = websocket.Upgrader{
	Subprotocols: []string{"nexushub.widget.v1"},
	CheckOrigin: func(r *http.Request) bool {
		return true
	},
}

func NewClient(hub *Hub, conn *websocket.Conn, userID string, presence PresenceManager) *Client {
	return &Client{
		hub:      hub,
		conn:     conn,
		send:     make(chan []byte, 256),
		topics:   make(map[string]struct{}),
		userID:   userID,
		presence: presence,
	}
}

func NewGuestClient(hub *Hub, conn *websocket.Conn, userID string, presence PresenceManager, topic string, valid func() bool) *Client {
	client := NewClient(hub, conn, userID, presence)
	client.guest = true
	client.allowedGuestTopic = topic
	client.guestValid = valid
	return client
}

func (c *Client) subscribeAllowed(topic string) bool {
	if !c.guest {
		return c.staffTopicAllowed(topic)
	}
	const prefix = "conversation:"
	conversationID := strings.TrimPrefix(topic, prefix)
	if !strings.HasPrefix(topic, prefix) || conversationID == "" || strings.Contains(conversationID, ":") {
		return false
	}
	if c.allowedGuestTopic != topic || c.guestValid == nil || !c.guestValid() {
		return false
	}
	c.guestTopic = topic
	return true
}

func (c *Client) typingAllowed(topic string) bool {
	if !c.guest {
		return c.hub.isSubscribed(c, topic) && c.staffTopicAllowed(topic)
	}
	return c.guestTopic != "" && topic == c.guestTopic && c.guestValid != nil && c.guestValid()
}

func Upgrade(w http.ResponseWriter, r *http.Request) (*websocket.Conn, error) {
	return upgrader.Upgrade(w, r, nil)
}

func (c *Client) ReadPump() {
	ctx := context.Background()
	_ = c.presence.MarkWsOnline(ctx, c.userID)
	c.hub.trackSession(c)

	defer func() {
		c.hub.untrackSession(c)
		_ = c.presence.ClearWsOnline(context.Background(), c.userID)
		c.hub.removeClientAllTopics(c)
		_ = c.conn.Close()
	}()

	c.conn.SetReadLimit(maxMessageSize)
	_ = c.conn.SetReadDeadline(time.Now().Add(pongWait))
	c.conn.SetPongHandler(func(string) error {
		_ = c.presence.RefreshWsOnline(context.Background(), c.userID)
		return c.conn.SetReadDeadline(time.Now().Add(pongWait))
	})

	for {
		_, message, err := c.conn.ReadMessage()
		if err != nil {
			break
		}

		var cmd ClientCommand
		if err := json.Unmarshal(message, &cmd); err != nil {
			log.Printf("invalid ws command: %v", err)
			continue
		}

		switch cmd.Action {
		case "subscribe":
			for _, topic := range cmd.Topics {
				if topic != "" {
					if c.subscribeAllowed(topic) {
						c.hub.Subscribe(c, topic)
					} else {
						log.Printf("rejected ws subscribe: guest=%v topic=%s", c.guest, topic)
					}
				}
			}
		case "unsubscribe":
			for _, topic := range cmd.Topics {
				if topic != "" {
					c.hub.Unsubscribe(c, topic)
				}
			}
		case "ping":
			_ = c.conn.SetReadDeadline(time.Now().Add(pongWait))
			_ = c.presence.RefreshWsOnline(context.Background(), c.userID)
			select {
			case c.send <- []byte(`{"type":"pong"}`):
			default:
			}
		case "typing:start":
			if cmd.Topic != "" && c.typingAllowed(cmd.Topic) {
				event := map[string]any{
					"type":      "typing.started",
					"scope":     "conversation",
					"scopeId":   strings.TrimPrefix(cmd.Topic, "conversation:"),
					"timestamp": time.Now(),
					"data": map[string]any{
						"agentId": c.userID,
					},
				}
				c.hub.Broadcast(cmd.Topic, event)
			}
		case "typing:stop":
			if cmd.Topic != "" && c.typingAllowed(cmd.Topic) {
				event := map[string]any{
					"type":      "typing.stopped",
					"scope":     "conversation",
					"scopeId":   strings.TrimPrefix(cmd.Topic, "conversation:"),
					"timestamp": time.Now(),
					"data": map[string]any{
						"agentId": c.userID,
					},
				}
				c.hub.Broadcast(cmd.Topic, event)
			}
		default:
			log.Printf("unknown ws action: %s", cmd.Action)
		}
	}
}

func (c *Client) WritePump() {
	ticker := time.NewTicker(pingPeriod)
	defer func() {
		ticker.Stop()
		_ = c.conn.Close()
	}()

	for {
		select {
		case message, ok := <-c.send:
			if ok && !c.guest && !c.staffEventAllowed(message) {
				continue
			}
			if c.guest && (c.guestValid == nil || !c.guestValid()) {
				return
			}
			_ = c.conn.SetWriteDeadline(time.Now().Add(writeWait))
			if !ok {
				_ = c.conn.WriteMessage(websocket.CloseMessage, []byte{})
				return
			}

			w, err := c.conn.NextWriter(websocket.TextMessage)
			if err != nil {
				return
			}
			_, _ = w.Write(message)

			if err := w.Close(); err != nil {
				return
			}

		case <-ticker.C:
			_ = c.conn.SetWriteDeadline(time.Now().Add(writeWait))
			if err := c.conn.WriteMessage(websocket.PingMessage, nil); err != nil {
				return
			}
		}
	}
}

func (c *Client) Close() {
	_ = c.conn.Close()
}
