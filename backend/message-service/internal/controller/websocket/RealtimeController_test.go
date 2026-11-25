package websocket

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/gin-gonic/gin"
	gorilla "github.com/gorilla/websocket"
	"iuh.fit/message-service/internal/membership"
	"iuh.fit/message-service/internal/realtime"
)

type fakeMembers struct {
	members map[string]membership.Member
	err     error
}

func (f fakeMembers) ActiveMember(ctx context.Context, tenantID, userID string) (membership.Member, error) {
	if f.err != nil {
		return membership.Member{}, f.err
	}
	member, ok := f.members[tenantID+"/"+userID]
	if !ok {
		return membership.Member{}, membership.ErrNotMember
	}
	return member, nil
}

type fakePresence struct {
	mu     sync.Mutex
	online []string
}

func (p *fakePresence) MarkWsOnline(ctx context.Context, userID string) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	p.online = append(p.online, userID)
	return nil
}

func (p *fakePresence) RefreshWsOnline(ctx context.Context, userID string) error { return nil }

func (p *fakePresence) ClearWsOnline(ctx context.Context, userID string) error { return nil }

func (p *fakePresence) marked() []string {
	p.mu.Lock()
	defer p.mu.Unlock()
	return append([]string(nil), p.online...)
}

func startServer(t *testing.T, members MemberVerifier) (*httptest.Server, *fakePresence) {
	t.Helper()
	gin.SetMode(gin.TestMode)
	router := gin.New()
	hub := realtime.NewHub()
	go hub.Run()
	presence := &fakePresence{}
	NewRealtimeController(router, hub, presence, members, nil)
	server := httptest.NewServer(router)
	t.Cleanup(server.Close)
	return server, presence
}

func dial(server *httptest.Server, query, userHeader string) (*gorilla.Conn, *http.Response, error) {
	url := "ws" + strings.TrimPrefix(server.URL, "http") + "/ws?" + query
	header := http.Header{}
	if userHeader != "" {
		header.Set("X-User-Id", userHeader)
	}
	return gorilla.DefaultDialer.Dial(url, header)
}

var activeMember = fakeMembers{members: map[string]membership.Member{
	"tenant-1/user-1": {ID: "member-1", Status: "ACTIVE"},
}}

func TestMemberConnectsAsTheirOwnMember(t *testing.T) {
	server, presence := startServer(t, activeMember)

	conn, _, err := dial(server, "userId=member-1&tenantId=tenant-1", "user-1")
	if err != nil {
		t.Fatalf("expected the handshake to succeed, got %v", err)
	}
	defer conn.Close()

	deadline := time.Now().Add(2 * time.Second)
	for len(presence.marked()) == 0 && time.Now().Before(deadline) {
		time.Sleep(10 * time.Millisecond)
	}
	if marked := presence.marked(); len(marked) != 1 || marked[0] != "member-1" {
		t.Fatalf("presence must use the verified member id, got %v", marked)
	}
}

func TestMemberIdIsTakenFromMembershipWhenNotGiven(t *testing.T) {
	server, presence := startServer(t, activeMember)

	conn, _, err := dial(server, "tenantId=tenant-1", "user-1")
	if err != nil {
		t.Fatalf("expected the handshake to succeed, got %v", err)
	}
	defer conn.Close()

	deadline := time.Now().Add(2 * time.Second)
	for len(presence.marked()) == 0 && time.Now().Before(deadline) {
		time.Sleep(10 * time.Millisecond)
	}
	if marked := presence.marked(); len(marked) != 1 || marked[0] != "member-1" {
		t.Fatalf("expected member-1, got %v", marked)
	}
}

func TestRejectsAConnectionWithoutGatewayIdentity(t *testing.T) {
	server, _ := startServer(t, activeMember)

	_, res, err := dial(server, "userId=member-1&tenantId=tenant-1", "")
	assertRejected(t, res, err, http.StatusUnauthorized)
}

func TestRejectsAConnectionWithoutTenant(t *testing.T) {
	server, _ := startServer(t, activeMember)

	_, res, err := dial(server, "userId=member-1", "user-1")
	assertRejected(t, res, err, http.StatusBadRequest)
}

func TestRejectsAUserWhoIsNotAMember(t *testing.T) {
	server, _ := startServer(t, activeMember)

	_, res, err := dial(server, "tenantId=tenant-2", "user-1")
	assertRejected(t, res, err, http.StatusForbidden)
}

func TestRejectsImpersonatingAnotherMember(t *testing.T) {
	server, presence := startServer(t, activeMember)

	_, res, err := dial(server, "userId=member-of-someone-else&tenantId=tenant-1", "user-1")
	assertRejected(t, res, err, http.StatusForbidden)
	if len(presence.marked()) != 0 {
		t.Fatal("a rejected handshake must not mark anyone online")
	}
}

func TestRejectsWhenMembershipCannotBeChecked(t *testing.T) {
	server, _ := startServer(t, fakeMembers{err: errors.New("membership down")})

	_, res, err := dial(server, "userId=member-1&tenantId=tenant-1", "user-1")
	assertRejected(t, res, err, http.StatusForbidden)
}

func TestLegacyAppIdConnectionIsNoLongerAccepted(t *testing.T) {
	server, _ := startServer(t, activeMember)

	_, res, err := dial(server, "appId=some-app", "")
	assertRejected(t, res, err, http.StatusUnauthorized)
}

func assertRejected(t *testing.T, res *http.Response, err error, status int) {
	t.Helper()
	if err == nil {
		t.Fatal("expected the handshake to be rejected")
	}
	if res == nil || res.StatusCode != status {
		got := 0
		if res != nil {
			got = res.StatusCode
		}
		t.Fatalf("expected status %d, got %d (%v)", status, got, err)
	}
}
