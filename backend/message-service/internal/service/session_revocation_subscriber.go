package service

import (
	"context"
	"log"
	"strings"

	"github.com/redis/go-redis/v9"
)

const SessionRevokedChannel = "session.revoked"

type SessionCloser interface {
	CloseSession(sessionID string) int
}

type SessionRevocationSubscriber struct {
	rdb    *redis.Client
	closer SessionCloser
}

func NewSessionRevocationSubscriber(rdb *redis.Client, closer SessionCloser) *SessionRevocationSubscriber {
	return &SessionRevocationSubscriber{rdb: rdb, closer: closer}
}

func (s *SessionRevocationSubscriber) Run(ctx context.Context) {
	sub := s.rdb.Subscribe(ctx, SessionRevokedChannel)
	defer sub.Close()

	for msg := range sub.Channel() {
		s.handle(msg.Payload)
	}
}

func (s *SessionRevocationSubscriber) handle(payload string) {
	sessionID := strings.TrimSpace(payload)
	if sessionID == "" {
		return
	}
	if closed := s.closer.CloseSession(sessionID); closed > 0 {
		log.Printf("closed %d websocket(s) of revoked session %s", closed, sessionID)
	}
}
