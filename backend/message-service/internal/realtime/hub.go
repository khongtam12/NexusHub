package realtime

import (
	"context"
	"encoding/json"
	"log"
	"strings"
	"sync"
	"time"
)

type Hub struct {
	visibility func(context.Context, string, string, string) bool
	mu         sync.RWMutex
	rooms      map[string]map[*Client]struct{}
	sessions   map[string]map[*Client]struct{}
	tenants    ConversationTenants
	register   chan subscription
	unregister chan subscription
	broadcast  chan OutboundMessage
}

type subscription struct {
	client *Client
	topic  string
}

func NewHub() *Hub {
	return &Hub{
		rooms:      make(map[string]map[*Client]struct{}),
		sessions:   make(map[string]map[*Client]struct{}),
		register:   make(chan subscription),
		unregister: make(chan subscription),
		broadcast:  make(chan OutboundMessage, 256),
	}
}

func (h *Hub) Run() {
	for {
		select {
		case sub := <-h.register:
			h.addClient(sub.topic, sub.client)

		case sub := <-h.unregister:
			h.removeClient(sub.topic, sub.client)

		case msg := <-h.broadcast:
			h.sendToTopic(msg.Topic, msg.Payload, msg.StaffOnly)
		}
	}
}

func (h *Hub) Subscribe(client *Client, topic string) {
	h.register <- subscription{client: client, topic: topic}
}

func (h *Hub) Unsubscribe(client *Client, topic string) {
	h.unregister <- subscription{client: client, topic: topic}
}

func (h *Hub) Broadcast(topic string, payload any) {
	h.publish(topic, payload, false)
}

func (h *Hub) BroadcastStaffOnly(topic string, payload any) {
	h.publish(topic, payload, true)
}

func (h *Hub) publish(topic string, payload any, staffOnly bool) {
	data, err := json.Marshal(payload)
	if err != nil {
		log.Printf("failed to marshal broadcast payload for topic=%s: %v", topic, err)
		return
	}
	h.broadcast <- OutboundMessage{
		Topic:     topic,
		Payload:   data,
		StaffOnly: staffOnly,
	}
}

func (h *Hub) addClient(topic string, client *Client) {
	h.mu.Lock()
	defer h.mu.Unlock()

	if _, ok := h.rooms[topic]; !ok {
		h.rooms[topic] = make(map[*Client]struct{})
	}
	h.rooms[topic][client] = struct{}{}
	client.topics[topic] = struct{}{}

	if strings.HasPrefix(topic, "conversation:") {
		userIDs := make([]string, 0, len(h.rooms[topic]))
		for c := range h.rooms[topic] {
			if c.userID != "" {
				userIDs = append(userIDs, c.userID)
			}
		}
		event := map[string]any{
			"type":      "presence.updated",
			"scope":     "conversation",
			"scopeId":   strings.TrimPrefix(topic, "conversation:"),
			"timestamp": time.Now(),
			"data": map[string]any{
				"viewers": userIDs,
			},
		}
		go h.Broadcast(topic, event)
	}
}

func (h *Hub) removeClient(topic string, client *Client) {
	h.mu.Lock()
	defer h.mu.Unlock()

	if room, ok := h.rooms[topic]; ok {
		delete(room, client)
		if len(room) == 0 {
			delete(h.rooms, topic)
		}
	}
	delete(client.topics, topic)

	if strings.HasPrefix(topic, "conversation:") {
		userIDs := []string{}
		if room, ok := h.rooms[topic]; ok {
			userIDs = make([]string, 0, len(room))
			for c := range room {
				if c.userID != "" {
					userIDs = append(userIDs, c.userID)
				}
			}
		}
		event := map[string]any{
			"type":      "presence.updated",
			"scope":     "conversation",
			"scopeId":   strings.TrimPrefix(topic, "conversation:"),
			"timestamp": time.Now(),
			"data": map[string]any{
				"viewers": userIDs,
			},
		}
		go h.Broadcast(topic, event)
	}
}

func (h *Hub) removeClientAllTopics(client *Client) {
	h.mu.Lock()
	defer h.mu.Unlock()

	for topic := range client.topics {
		if room, ok := h.rooms[topic]; ok {
			delete(room, client)
			if len(room) == 0 {
				delete(h.rooms, topic)
			}
		}

		if strings.HasPrefix(topic, "conversation:") {
			userIDs := []string{}
			if room, ok := h.rooms[topic]; ok {
				userIDs = make([]string, 0, len(room))
				for c := range room {
					if c.userID != "" {
						userIDs = append(userIDs, c.userID)
					}
				}
			}
			event := map[string]any{
				"type":      "presence.updated",
				"scope":     "conversation",
				"scopeId":   strings.TrimPrefix(topic, "conversation:"),
				"timestamp": time.Now(),
				"data": map[string]any{
					"viewers": userIDs,
				},
			}
			go h.Broadcast(topic, event)
		}
	}
	client.topics = make(map[string]struct{})
}

func (h *Hub) sendToTopic(topic string, payload []byte, staffOnly bool) {
	h.mu.RLock()
	defer h.mu.RUnlock()

	room, ok := h.rooms[topic]
	if !ok {
		return
	}

	for client := range room {
		if staffOnly && client.guest {
			continue
		}
		select {
		case client.send <- payload:
		default:
			log.Printf("client send buffer full, closing client topic=%s", topic)
			go client.Close()
		}
	}
}
