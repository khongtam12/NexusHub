package websocket

import (
	"net/http"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/realtime"
)

type RealtimeController struct {
	hub *realtime.Hub
}

func NewRealtimeController(r *gin.Engine, hub *realtime.Hub) {
	ctrl := &RealtimeController{hub: hub}

	r.GET("/ws", ctrl.HandleWebSocket)
}

func (h *RealtimeController) HandleWebSocket(c *gin.Context) {
	// Ví dụ đơn giản: lấy userID từ query, sau này thay bằng token/cookie auth
	userID := c.Query("userId")
	if userID == "" {
		c.JSON(http.StatusBadRequest, gin.H{"message": "userId is required"})
		return
	}

	conn, err := realtime.Upgrade(c.Writer, c.Request)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"message": "failed to upgrade websocket"})
		return
	}

	client := realtime.NewClient(h.hub, conn, userID)

	go client.WritePump()
	client.ReadPump()
}
