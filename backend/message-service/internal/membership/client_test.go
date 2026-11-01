package membership

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
)

func membershipServer(t *testing.T) *httptest.Server {
	t.Helper()
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/v1/member/tenant/t1/user/active/detail":
			_, _ = w.Write([]byte(`{"id":"member-1","status":"ACTIVE","role":"AGENT"}`))
		case "/api/v1/member/tenant/t1/user/suspended/detail":
			_, _ = w.Write([]byte(`{"id":"member-2","status":"SUSPENDED"}`))
		case "/api/v1/member/tenant/t1/user/stranger/detail":
			w.WriteHeader(http.StatusOK)
		default:
			w.WriteHeader(http.StatusInternalServerError)
		}
	}))
	t.Cleanup(server.Close)
	return server
}

func TestActiveMemberIsReturned(t *testing.T) {
	server := membershipServer(t)
	member, err := NewClient(server.URL, server.Client()).ActiveMember(context.Background(), "t1", "active")

	if err != nil || member.ID != "member-1" {
		t.Fatalf("expected member-1, got %+v, %v", member, err)
	}
}

func TestSuspendedMemberIsRejected(t *testing.T) {
	server := membershipServer(t)
	_, err := NewClient(server.URL, server.Client()).ActiveMember(context.Background(), "t1", "suspended")

	if !errors.Is(err, ErrNotMember) {
		t.Fatalf("expected ErrNotMember, got %v", err)
	}
}

func TestEmptyBodyMeansNotAMember(t *testing.T) {
	server := membershipServer(t)
	_, err := NewClient(server.URL, server.Client()).ActiveMember(context.Background(), "t1", "stranger")

	if !errors.Is(err, ErrNotMember) {
		t.Fatalf("expected ErrNotMember, got %v", err)
	}
}

func TestServerErrorIsAFailureNotAMember(t *testing.T) {
	server := membershipServer(t)
	_, err := NewClient(server.URL, server.Client()).ActiveMember(context.Background(), "t1", "boom")

	if err == nil || errors.Is(err, ErrNotMember) {
		t.Fatalf("expected a lookup failure, got %v", err)
	}
}

func TestBlankIdsAreRejectedWithoutCalling(t *testing.T) {
	client := NewClient("http://127.0.0.1:1", http.DefaultClient)

	if _, err := client.ActiveMember(context.Background(), "", "u"); !errors.Is(err, ErrNotMember) {
		t.Fatalf("expected ErrNotMember for a blank tenant, got %v", err)
	}
	if _, err := client.ActiveMember(context.Background(), "t", " "); !errors.Is(err, ErrNotMember) {
		t.Fatalf("expected ErrNotMember for a blank user, got %v", err)
	}
}
