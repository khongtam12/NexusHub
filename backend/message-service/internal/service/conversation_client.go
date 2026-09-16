package service

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"strings"
	"time"
)

type conversationSendabilityResponse struct {
	Data struct {
		CanSend bool   `json:"canSend"`
		Reason  string `json:"reason"`
		Status  string `json:"status"`
	} `json:"data"`
}

func checkConversationChannelSendable(ctx context.Context, conversationID string) (bool, string, error) {
	if strings.TrimSpace(conversationID) == "" {
		return true, "", nil
	}

	baseURL := os.Getenv("CONVERSATION_SERVICE_URL")
	if baseURL == "" {
		baseURL = "http://localhost:8086"
	}

	requestCtx, cancel := context.WithTimeout(ctx, 3*time.Second)
	defer cancel()

	url := strings.TrimRight(baseURL, "/") + "/api/v1/conversations/" + conversationID + "/channel-sendability"
	req, err := http.NewRequestWithContext(requestCtx, http.MethodGet, url, nil)
	if err != nil {
		return true, "", err
	}

	res, err := http.DefaultClient.Do(req)
	if err != nil {
		return true, "", err
	}
	defer res.Body.Close()

	if res.StatusCode < 200 || res.StatusCode >= 300 {
		return true, "", fmt.Errorf("cannot verify conversation channel status")
	}

	var payload conversationSendabilityResponse
	if err := json.NewDecoder(res.Body).Decode(&payload); err != nil {
		return true, "", err
	}

	if !payload.Data.CanSend {
		if payload.Data.Reason != "" {
			return false, payload.Data.Reason, nil
		}
		if payload.Data.Status != "" {
			return false, fmt.Sprintf("channel is not active: %s", payload.Data.Status), nil
		}
		return false, "channel is not active", nil
	}

	return true, "", nil
}
