package conversationtenant

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestResolvesAndCachesTheTenant(t *testing.T) {
	calls := 0
	resolver := NewResolver(func(ctx context.Context, conversationID string) (string, error) {
		calls++
		return "tenant-" + conversationID, nil
	})

	for i := 0; i < 3; i++ {
		tenant, err := resolver.TenantOf(context.Background(), "c1")
		if err != nil || tenant != "tenant-c1" {
			t.Fatalf("expected tenant-c1, got %q, %v", tenant, err)
		}
	}
	if calls != 1 {
		t.Fatalf("expected one lookup thanks to the cache, got %d", calls)
	}
}

func TestLooksUpAgainAfterTheEntryExpires(t *testing.T) {
	calls := 0
	resolver := NewResolver(func(ctx context.Context, conversationID string) (string, error) {
		calls++
		return "tenant", nil
	})
	now := time.Now()
	resolver.now = func() time.Time { return now }

	_, _ = resolver.TenantOf(context.Background(), "c1")
	now = now.Add(defaultTTL + time.Second)
	_, _ = resolver.TenantOf(context.Background(), "c1")

	if calls != 2 {
		t.Fatalf("expected a fresh lookup after expiry, got %d calls", calls)
	}
}

func TestErrorsAndEmptyTenantsAreNotCached(t *testing.T) {
	calls := 0
	resolver := NewResolver(func(ctx context.Context, conversationID string) (string, error) {
		calls++
		if calls == 1 {
			return "", errors.New("down")
		}
		if calls == 2 {
			return "", nil
		}
		return "tenant", nil
	})

	if _, err := resolver.TenantOf(context.Background(), "c1"); err == nil {
		t.Fatal("a lookup error must be returned")
	}
	if _, err := resolver.TenantOf(context.Background(), "c1"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("an empty tenant must be reported as not found, got %v", err)
	}
	if tenant, err := resolver.TenantOf(context.Background(), "c1"); err != nil || tenant != "tenant" {
		t.Fatalf("expected the third lookup to succeed, got %q, %v", tenant, err)
	}
}

func TestBlankConversationIdIsRejectedWithoutLookup(t *testing.T) {
	resolver := NewResolver(func(ctx context.Context, conversationID string) (string, error) {
		t.Fatal("lookup must not be called for a blank id")
		return "", nil
	})

	if _, err := resolver.TenantOf(context.Background(), "  "); !errors.Is(err, ErrNotFound) {
		t.Fatalf("expected ErrNotFound, got %v", err)
	}
}

func TestCacheStaysBounded(t *testing.T) {
	resolver := NewResolver(func(ctx context.Context, conversationID string) (string, error) {
		return "tenant", nil
	})
	resolver.maxEntries = 2

	for _, id := range []string{"a", "b", "c", "d"} {
		_, _ = resolver.TenantOf(context.Background(), id)
	}
	if len(resolver.entries) > 2 {
		t.Fatalf("cache grew beyond its limit: %d entries", len(resolver.entries))
	}
}

func TestHTTPLookupReadsTheTenantFromConversationService(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/v1/conversations/c1":
			_, _ = w.Write([]byte(`{"status":200,"data":{"id":"c1","tenantId":"tenant-1"}}`))
		case "/api/v1/conversations/missing":
			w.WriteHeader(http.StatusBadRequest)
		default:
			w.WriteHeader(http.StatusInternalServerError)
		}
	}))
	defer server.Close()
	lookup := httpLookup(server.URL, server.Client())

	if tenant, err := lookup(context.Background(), "c1"); err != nil || tenant != "tenant-1" {
		t.Fatalf("expected tenant-1, got %q, %v", tenant, err)
	}
	if _, err := lookup(context.Background(), "missing"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("expected ErrNotFound for an unknown conversation, got %v", err)
	}
	if _, err := lookup(context.Background(), "boom"); err == nil || errors.Is(err, ErrNotFound) {
		t.Fatalf("a server error must be reported as a lookup failure, got %v", err)
	}
}
