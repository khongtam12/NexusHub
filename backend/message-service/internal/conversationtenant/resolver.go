package conversationtenant

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"sync"
	"time"
)

const (
	defaultTTL        = 10 * time.Minute
	defaultMaxEntries = 10000
	lookupTimeout     = 3 * time.Second
)

var ErrNotFound = errors.New("conversation tenant not found")

type Lookup func(ctx context.Context, conversationID string) (string, error)

type Visibility func(context.Context, string, string, string) bool

type ReplyAccess func(context.Context, string, string, string) (string, int)

func NewHTTPReplyAccess() ReplyAccess {
	base := strings.TrimRight(os.Getenv("CONVERSATION_SERVICE_URL"), "/")
	if base == "" {
		base = "http://localhost:8086"
	}
	client := &http.Client{Timeout: lookupTimeout, CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	}}
	return func(ctx context.Context, tenant, user, conversation string) (string, int) {
		req, err := http.NewRequestWithContext(ctx, http.MethodGet,
			base+"/internal/conversation-visibility/"+url.PathEscape(conversation)+"/reply", nil)
		if err != nil {
			return "", http.StatusServiceUnavailable
		}
		req.Header.Set("X-Tenant-Id", tenant)
		req.Header.Set("X-User-Id", user)
		res, err := client.Do(req)
		if err != nil {
			return "", http.StatusServiceUnavailable
		}
		defer res.Body.Close()
		if res.StatusCode == http.StatusForbidden || res.StatusCode == http.StatusNotFound {
			return "", res.StatusCode
		}
		var reply struct {
			MemberID string `json:"memberId"`
		}
		if res.StatusCode != http.StatusOK ||
			json.NewDecoder(io.LimitReader(res.Body, 4096)).Decode(&reply) != nil || reply.MemberID == "" {
			return "", http.StatusServiceUnavailable
		}
		return reply.MemberID, http.StatusOK
	}
}

func NewHTTPVisibility() Visibility {
	base := strings.TrimRight(os.Getenv("CONVERSATION_SERVICE_URL"), "/")
	if base == "" {
		base = "http://localhost:8086"
	}
	client := &http.Client{Timeout: lookupTimeout, CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	}}
	return func(ctx context.Context, tenant, user, conversation string) bool {
		if tenant == "" || user == "" || conversation == "" {
			return false
		}
		req, err := http.NewRequestWithContext(ctx, http.MethodGet,
			base+"/internal/conversation-visibility/"+url.PathEscape(conversation), nil)
		if err != nil {
			return false
		}
		req.Header.Set("X-Tenant-Id", tenant)
		req.Header.Set("X-User-Id", user)
		res, err := client.Do(req)
		if err != nil {
			return false
		}
		defer res.Body.Close()
		return res.StatusCode == http.StatusNoContent
	}
}

type entry struct {
	tenantID string
	expires  time.Time
}

type Resolver struct {
	lookup     Lookup
	ttl        time.Duration
	maxEntries int
	now        func() time.Time

	mu      sync.Mutex
	entries map[string]entry
}

func NewResolver(lookup Lookup) *Resolver {
	return &Resolver{
		lookup:     lookup,
		ttl:        defaultTTL,
		maxEntries: defaultMaxEntries,
		now:        time.Now,
		entries:    make(map[string]entry),
	}
}

func NewHTTPResolver() *Resolver {
	baseURL := os.Getenv("CONVERSATION_SERVICE_URL")
	if baseURL == "" {
		baseURL = "http://localhost:8086"
	}
	return NewResolver(httpLookup(strings.TrimRight(baseURL, "/"), http.DefaultClient))
}

func (r *Resolver) TenantOf(ctx context.Context, conversationID string) (string, error) {
	conversationID = strings.TrimSpace(conversationID)
	if conversationID == "" {
		return "", ErrNotFound
	}

	now := r.now()
	r.mu.Lock()
	cached, ok := r.entries[conversationID]
	r.mu.Unlock()
	if ok && now.Before(cached.expires) {
		return cached.tenantID, nil
	}

	lookupCtx, cancel := context.WithTimeout(ctx, lookupTimeout)
	defer cancel()
	tenantID, err := r.lookup(lookupCtx, conversationID)
	if err != nil {
		return "", err
	}
	if tenantID == "" {
		return "", ErrNotFound
	}

	r.mu.Lock()
	r.store(conversationID, tenantID, now)
	r.mu.Unlock()
	return tenantID, nil
}

func (r *Resolver) store(conversationID, tenantID string, now time.Time) {
	if len(r.entries) >= r.maxEntries {
		for id, cached := range r.entries {
			if !now.Before(cached.expires) {
				delete(r.entries, id)
			}
		}
	}
	if len(r.entries) >= r.maxEntries {
		for id := range r.entries {
			delete(r.entries, id)
			break
		}
	}
	r.entries[conversationID] = entry{tenantID: tenantID, expires: now.Add(r.ttl)}
}

type conversationResponse struct {
	Data struct {
		TenantID string `json:"tenantId"`
	} `json:"data"`
}

func httpLookup(baseURL string, client *http.Client) Lookup {
	return func(ctx context.Context, conversationID string) (string, error) {
		endpoint := baseURL + "/api/v1/conversations/" + url.PathEscape(conversationID)
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
		if err != nil {
			return "", err
		}
		res, err := client.Do(req)
		if err != nil {
			return "", err
		}
		defer res.Body.Close()

		if res.StatusCode == http.StatusNotFound || res.StatusCode == http.StatusBadRequest {
			return "", ErrNotFound
		}
		if res.StatusCode < 200 || res.StatusCode >= 300 {
			return "", fmt.Errorf("conversation lookup failed with status %d", res.StatusCode)
		}

		var payload conversationResponse
		if err := json.NewDecoder(res.Body).Decode(&payload); err != nil {
			return "", err
		}
		return payload.Data.TenantID, nil
	}
}
