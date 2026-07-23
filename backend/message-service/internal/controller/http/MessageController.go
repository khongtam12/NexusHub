package http

import (
	"net/http"
	"strconv"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/domain"
)

type MessageController struct {
	service domain.MessageService
}

func NewMessageController(r *gin.Engine, svc domain.MessageService) {
	ctrl := &MessageController{service: svc}

	api := r.Group("/api/v1/messages")
	{
		api.POST("", ctrl.SendMessage)
		api.GET("/conversation/:conversationId", ctrl.GetMessages)
		api.PATCH("/:messageId/status", ctrl.UpdateStatus)
	}
}

func (h *MessageController) SendMessage(c *gin.Context) {
	var msg domain.Message
	if err := c.ShouldBindJSON(&msg); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	res, err := h.service.SendMessage(c.Request.Context(), &msg)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusCreated, gin.H{"data": res})
}

func (h *MessageController) GetMessages(c *gin.Context) {
	conversationID := c.Param("conversationId")
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	page, _ := strconv.Atoi(c.DefaultQuery("page", "1"))

	messages, err := h.service.GetConversationMessages(c.Request.Context(), conversationID, limit, page)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"data": messages})
}

func (h *MessageController) UpdateStatus(c *gin.Context) {
	messageID := c.Param("messageId")
	var req struct {
		Status domain.DeliveryStatus `json:"status"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	err := h.service.UpdateStatus(c.Request.Context(), messageID, req.Status)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "Status updated successfully"})
}
