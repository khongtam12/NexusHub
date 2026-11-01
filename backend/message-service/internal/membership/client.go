package membership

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
	"time"
)

const lookupTimeout = 3 * time.Second

var ErrNotMember = errors.New("user is not an active member of the workspace")

type Member struct {
	ID     string `json:"id"`
	Status string `json:"status"`
}

type Client struct {
	baseURL    string
	httpClient *http.Client
}

func NewClient(baseURL string, httpClient *http.Client) *Client {
	return &Client{baseURL: strings.TrimRight(baseURL, "/"), httpClient: httpClient}
}

func NewClientFromEnv() *Client {
	baseURL := os.Getenv("MEMBERSHIP_SERVICE_URL")
	if baseURL == "" {
		baseURL = "http://localhost:8083"
	}
	return NewClient(baseURL, http.DefaultClient)
}

func (c *Client) ActiveMember(ctx context.Context, tenantID, userID string) (Member, error) {
	if strings.TrimSpace(tenantID) == "" || strings.TrimSpace(userID) == "" {
		return Member{}, ErrNotMember
	}

	lookupCtx, cancel := context.WithTimeout(ctx, lookupTimeout)
	defer cancel()

	endpoint := fmt.Sprintf("%s/api/v1/member/tenant/%s/user/%s/detail",
		c.baseURL, url.PathEscape(tenantID), url.PathEscape(userID))
	req, err := http.NewRequestWithContext(lookupCtx, http.MethodGet, endpoint, nil)
	if err != nil {
		return Member{}, err
	}
	res, err := c.httpClient.Do(req)
	if err != nil {
		return Member{}, err
	}
	defer res.Body.Close()

	if res.StatusCode < 200 || res.StatusCode >= 300 {
		return Member{}, fmt.Errorf("membership lookup failed with status %d", res.StatusCode)
	}

	body, err := io.ReadAll(io.LimitReader(res.Body, 1<<20))
	if err != nil {
		return Member{}, err
	}
	if len(strings.TrimSpace(string(body))) == 0 {
		return Member{}, ErrNotMember
	}

	var member Member
	if err := json.Unmarshal(body, &member); err != nil {
		return Member{}, err
	}
	if member.ID == "" || !strings.EqualFold(member.Status, "ACTIVE") {
		return Member{}, ErrNotMember
	}
	return member, nil
}
