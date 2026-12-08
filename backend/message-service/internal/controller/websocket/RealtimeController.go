package websocket

import (
	"context"
	"crypto/sha256"
	"errors"
	"fmt"
	"log"
	"net/http"
	"regexp"
	"strconv"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	gorilla "github.com/gorilla/websocket"
	"github.com/redis/go-redis/v9"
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
	store    *redis.Client
}

func NewRealtimeController(r *gin.Engine, hub *realtime.Hub, presence realtime.PresenceManager, members MemberVerifier, store *redis.Client) {
	ctrl := &RealtimeController{hub: hub, presence: presence, members: members, store: store}
	r.GET("/ws", ctrl.HandleWebSocket)
	r.GET("/ws/guest", ctrl.HandleGuestWebSocket)
}

var widgetTicket = regexp.MustCompile(`^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$`)

func (h *RealtimeController) HandleGuestWebSocket(c *gin.Context) {
	protocols := gorilla.Subprotocols(c.Request)
	if len(protocols) != 2 || protocols[0] != "nexushub.widget.v1" || h.store == nil {
		c.AbortWithStatus(http.StatusUnauthorized)
		return
	}
	if !widgetTicket.MatchString(protocols[1]) {
		c.AbortWithStatus(http.StatusUnauthorized)
		return
	}
	origins := c.Request.Header.Values("Origin")
	if len(origins) != 1 || origins[0] == "" || origins[0] == "null" {
		c.AbortWithStatus(http.StatusForbidden)
		return
	}
	ctx, cancel := context.WithTimeout(c.Request.Context(), 2*time.Second)
	raw, err := h.store.GetDel(ctx, "widget:grant:ws:"+protocols[1]).Result()
	cancel()
	fields := strings.Split(raw, "\n")
	if err != nil || len(fields) != 9 || fields[2] == "" || fields[5] == "" {
		c.AbortWithStatus(http.StatusUnauthorized)
		return
	}
	// Browsers serialize Origin canonically; the ticket contains that exact origin.
	if origins[0] != fields[3] {
		c.AbortWithStatus(http.StatusForbidden)
		return
	}
	exp, err := strconv.ParseInt(fields[8], 10, 64)
	valid := func() bool {
		if time.Now().Unix() >= exp {
			return false
		}
		if fields[6] == "" {
			return fields[7] == ""
		}
		ctx, cancel := context.WithTimeout(context.Background(), time.Second)
		defer cancel()
		value, err := h.store.Get(ctx, fields[6]).Result()
		return err == nil && fmt.Sprintf("%x", sha256.Sum256([]byte(value))) == fields[7]
	}
	if err != nil || !valid() {
		c.AbortWithStatus(http.StatusUnauthorized)
		return
	}

	conn, err := realtime.Upgrade(c.Writer, c.Request)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"message": "failed to upgrade websocket"})
		return
	}

	client := realtime.NewGuestClient(h.hub, conn, fields[5], h.presence, "conversation:"+fields[2], valid)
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
	client.SetAuthUserID(identityUserID)
	client.SetSessionID(c.GetHeader("X-Session-Id"))
	client.SetTenantID(tenantID)
	go client.WritePump()
	client.ReadPump()
}
