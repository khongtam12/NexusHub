package http

import (
	"net/http"
	"strconv"
	"time"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	"iuh.fit/message-service/pkg/response"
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
		api.GET("/conversation/:conversationId/portal", ctrl.GetMessagesByContact)
		api.PATCH("/:messageId/status", ctrl.UpdateStatus)
		api.POST("/:messageId/reactions", ctrl.ToggleReaction)
	}
}

func (h *MessageController) SendMessage(c *gin.Context) {
	var req dto.SendMessageRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "Dữ liệu tin nhắn không hợp lệ", err)
		return
	}

	msg := req.ToDomain()
	res, err := h.service.SendMessage(c.Request.Context(), msg)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi gửi tin nhắn", err)
		return
	}

	response.Created(c, res)
}

func (h *MessageController) GetMessages(c *gin.Context) {
	conversationID := c.Param("conversationId")
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	beforeID := c.Query("before_id")
	if beforeID == "" {
		beforeID = c.Query("beforeId")
	}

	msgPage, err := h.service.GetConversationMessages(c.Request.Context(), conversationID, limit, beforeID)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi lấy lịch sử tin nhắn", err)
		return
	}

	response.Success(c, msgPage)
}

func (h *MessageController) GetMessagesByContact(c *gin.Context) {
	conversationID := c.Param("conversationId")
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	beforeID := c.Query("before_id")
	if beforeID == "" {
		beforeID = c.Query("beforeId")
	}

	msgPage, err := h.service.GetConversationMessagesByContact(c.Request.Context(), conversationID, limit, beforeID)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi lấy lịch sử tin nhắn", err)
		return
	}

	response.Success(c, msgPage)
}

func (h *MessageController) UpdateStatus(c *gin.Context) {
	messageID := c.Param("messageId")
	var req dto.UpdateStatusRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "Trạng thái không hợp lệ", err)
		return
	}

	err := h.service.UpdateStatus(c.Request.Context(), messageID, req.Status)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi cập nhật trạng thái tin nhắn", err)
		return
	}

	response.Success(c, "Cập nhật trạng thái tin nhắn thành công")
}

func (h *MessageController) ToggleReaction(c *gin.Context) {
	messageID := c.Param("messageId")
	var req struct {
		Emoji      string `json:"emoji" binding:"required"`
		UserID     string `json:"user_id" binding:"required"`
		UserAvatar string `json:"user_avatar"`
		UserName   string `json:"user_name"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "dữ liệu không hợp lệ", err)
		return
	}

	reaction := domain.Reaction{
		Emoji:     req.Emoji,
		UserID:    req.UserID,
		UserName:  req.UserName,
		CreatedAt: time.Now().UTC(),
	}
	reactions, conversationID, err := h.service.ToggleReaction(c.Request.Context(), messageID, reaction)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi cập nhật cảm xúc", err)
		return
	}
	response.Success(c, gin.H{
		"message_id":      messageID,
		"reactions":       reactions,
		"conversation_id": conversationID,
	})
}
