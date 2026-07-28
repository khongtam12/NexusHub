package http

import (
	"net/http"
	"strconv"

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
		api.PATCH("/:messageId/status", ctrl.UpdateStatus)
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
	page, _ := strconv.Atoi(c.DefaultQuery("page", "1"))

	messages, err := h.service.GetConversationMessages(c.Request.Context(), conversationID, limit, page)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi lấy lịch sử tin nhắn", err)
		return
	}

	response.Success(c, messages)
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
