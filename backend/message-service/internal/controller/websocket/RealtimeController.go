package websocket

import (
	"context"
	"errors"
	"log"
	"net/http"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/membership"
	"iuh.fit/message-service/internal/realtime"
)

type MemberVerifier interface {
	ActiveMember(ctx context.Context, tenantID, userID string) (membership.Member, error)
}

type RealtimeController struct {
	hub      *realtime.Hub
	presence realtime.PresenceManager
	members  MemberVerifier
}

func NewRealtimeController(r *gin.Engine, hub *realtime.Hub, presence realtime.PresenceManager, members MemberVerifier) {
	ctrl := &RealtimeController{hub: hub, presence: presence, members: members}
	r.GET("/ws", ctrl.HandleWebSocket)
	r.GET("/ws/guest", ctrl.HandleGuestWebSocket)
}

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
	identityUserID := c.GetHeader("X-User-Id")
	if identityUserID == "" {
		c.JSON(http.StatusUnauthorized, gin.H{"error": "Chưa xác thực"})
		return
	}

	tenantID := c.Query("tenantId")
	if tenantID == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Yêu cầu cung cấp tenantId!"})
		return
	}

	member, err := h.members.ActiveMember(c.Request.Context(), tenantID, identityUserID)
	if err != nil {
		if !errors.Is(err, membership.ErrNotMember) {
			log.Printf("rejected websocket: membership lookup failed for tenant=%s user=%s: %v",
				tenantID, identityUserID, err)
		}
		c.JSON(http.StatusForbidden, gin.H{"error": "Không có quyền truy cập workspace này"})
		return
	}

	if requested := c.Query("userId"); requested != "" && requested != member.ID {
		log.Printf("rejected websocket: user=%s asked for member=%s but is member=%s",
			identityUserID, requested, member.ID)
		c.JSON(http.StatusForbidden, gin.H{"error": "userId không khớp với tài khoản đăng nhập"})
		return
	}

	conn, err := realtime.Upgrade(c.Writer, c.Request)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"message": "failed to upgrade websocket"})
		return
	}

	client := realtime.NewClient(h.hub, conn, member.ID, h.presence)
	client.SetSessionID(c.GetHeader("X-Session-Id"))
	client.SetTenantID(tenantID)
	go client.WritePump()
	client.ReadPump()
}
