package websocket

import (
	"encoding/json"
	"fmt"
	"log"
	"net/http"
	"os"
	"strings"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/realtime"
	"iuh.fit/message-service/internal/service"
)

type RealtimeController struct {
	hub      *realtime.Hub
	presence *service.PresenceService
}

func NewRealtimeController(r *gin.Engine, hub *realtime.Hub, presence *service.PresenceService) {
	ctrl := &RealtimeController{hub: hub, presence: presence}
	r.GET("/ws", ctrl.HandleWebSocket)
	r.GET("/ws/guest", ctrl.HandleGuestWebSocket)
}

// HandleGuestWebSocket phục vụ widget của khách truy cập (không có JWT): chỉ được nghe đúng một
// cuộc hội thoại và không nhận ghi chú nội bộ (xem Client.subscribeAllowed, Hub.BroadcastStaffOnly).
func (h *RealtimeController) HandleGuestWebSocket(c *gin.Context) {
	guestID := c.Query("userId")
	if guestID == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Yêu cầu cung cấp userId!"})
		return
	}

	conn, err := realtime.Upgrade(c.Writer, c.Request)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"message": "failed to upgrade websocket"})
		return
	}

	client := realtime.NewGuestClient(h.hub, conn, guestID, h.presence)
	go client.WritePump()
	client.ReadPump()
}

func (h *RealtimeController) HandleWebSocket(c *gin.Context) {
	appID := c.Query("appId")
	channelID := c.Query("channelId")
	originHeader := c.Request.Header.Get("Origin")

	// 1. Kiểm tra tham số định danh
	if appID == "" && channelID == "" {
		userID := c.Query("userId")
		if userID == "" {
			c.JSON(http.StatusBadRequest, gin.H{"error": "Yêu cầu cung cấp appId, channelId hoặc userId!"})
			return
		}
		appID = userID
	}

	isDashboardConn := c.Query("userId") != ""
	if !isDashboardConn && appID != "" && originHeader != "" {
		isValidDomain := verifyDomainWithWorkspaceService(appID, originHeader)
		if !isValidDomain {
			log.Printf("❌ Rejected WebSocket connection from unverified Origin=%s for appId=%s", originHeader, appID)
			c.JSON(http.StatusForbidden, gin.H{"error": "Tên miền chưa được xác thực cho Workspace này!"})
			return
		}
	}

	// 3. Upgrade WebSocket Connection
	conn, err := realtime.Upgrade(c.Writer, c.Request)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"message": "failed to upgrade websocket"})
		return
	}

	client := realtime.NewClient(h.hub, conn, appID, h.presence)
	go client.WritePump()
	client.ReadPump()
}

// verifyDomainWithWorkspaceService gọi REST API sang workspace-service để verify domain
func verifyDomainWithWorkspaceService(appID string, origin string) bool {
	if origin == "" || strings.Contains(origin, "localhost") || strings.Contains(origin, "127.0.0.1") ||
		strings.Contains(origin, "192.168.") || strings.Contains(origin, "10.") || strings.Contains(origin, "172.") {
		return true
	}

	baseURL := os.Getenv("WORKSPACE_SERVICE_URL")
	if baseURL == "" {
		port := os.Getenv("WORKSPACE_SERVICE_PORT")
		if port == "" {
			port = "8082"
		}
		baseURL = fmt.Sprintf("http://localhost:%s", port)
	}

	url := fmt.Sprintf("%s/api/v1/domains/verify-origin?appId=%s&origin=%s", baseURL, appID, origin)

	resp, err := http.Get(url)
	if err != nil || resp.StatusCode != http.StatusOK {
		return false
	}
	defer resp.Body.Close()
	var isVerified bool
	if err := json.NewDecoder(resp.Body).Decode(&isVerified); err != nil {
		return false
	}
	return isVerified
}
