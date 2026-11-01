package realtime

import "testing"

func newSessionClient(hub *Hub, sessionID string) *Client {
	client := NewClient(hub, nil, "member", nil)
	client.SetSessionID(sessionID)
	hub.trackSession(client)
	return client
}

func TestCloseSessionClosesEveryClientOfThatSessionOnly(t *testing.T) {
	hub := NewHub()
	newSessionClient(hub, "revoked")
	newSessionClient(hub, "revoked")
	other := newSessionClient(hub, "still-valid")

	if closed := hub.CloseSession("revoked"); closed != 2 {
		t.Fatalf("expected 2 clients closed, got %d", closed)
	}
	if _, ok := hub.sessions["revoked"]; ok {
		t.Fatal("revoked session must be forgotten after closing")
	}
	if _, ok := hub.sessions["still-valid"][other]; !ok {
		t.Fatal("clients of other sessions must stay connected")
	}
}

func TestCloseUnknownSessionDoesNothing(t *testing.T) {
	hub := NewHub()
	newSessionClient(hub, "a")

	if closed := hub.CloseSession("missing"); closed != 0 {
		t.Fatalf("expected nothing closed, got %d", closed)
	}
	if closed := hub.CloseSession(""); closed != 0 {
		t.Fatalf("an empty session id must never match, got %d", closed)
	}
}

func TestClientsWithoutSessionAreNotTracked(t *testing.T) {
	hub := NewHub()
	newSessionClient(hub, "")

	if len(hub.sessions) != 0 {
		t.Fatal("a client without session id must not be tracked")
	}
}

func TestUntrackRemovesTheClientAndEmptySession(t *testing.T) {
	hub := NewHub()
	first := newSessionClient(hub, "s")
	second := newSessionClient(hub, "s")

	hub.untrackSession(first)
	if _, ok := hub.sessions["s"][second]; !ok {
		t.Fatal("the other client of the session must remain tracked")
	}

	hub.untrackSession(second)
	if _, ok := hub.sessions["s"]; ok {
		t.Fatal("an empty session must be removed")
	}
}
