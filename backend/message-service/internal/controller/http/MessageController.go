package http

import (
	"log"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/conversationtenant"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	"iuh.fit/message-service/pkg/response"
)

type MessageController struct {
	service         domain.MessageService
	visibility      conversationtenant.Visibility
	chatUploads     chatUploadService
	chatReads       chatReadService
	chatReplyAccess conversationtenant.ReplyAccess
}

func NewMessageController(r *gin.Engine, svc domain.MessageService, visibility conversationtenant.Visibility) {
	ctrl := newMessageController(svc, visibility)
	ctrl.registerRoutes(r)
}

func (ctrl *MessageController) registerRoutes(r *gin.Engine) {
	r.POST("/internal/messages/:messageId/facebook-parts", ctrl.rememberPrivatePart)
	r.POST("/internal/messages/:messageId/private-parts", ctrl.rememberPrivatePart)

	api := r.Group("/api/v1/messages")
	{
		api.POST("", ctrl.SendMessage)
		api.POST("/conversation/:conversationId/attachment-uploads", ctrl.StartChatUpload)
		api.GET("/conversation/:conversationId", ctrl.GetMessages)
		api.GET("/conversation/:conversationId/portal", ctrl.GetMessagesByContact)
		api.GET("/by-channel-message-id", ctrl.GetByChannelMessageID)
		api.GET("/by-id/:messageId", ctrl.GetByID)
		api.GET("/by-id/:messageId/attachment-urls", ctrl.GetChatAttachmentURLs)
		api.POST("/attachment-urls", ctrl.GetChatAttachmentURLsBatch)
		api.PATCH("/:messageId/channel-message-id", ctrl.UpdateChannelMessageID)
		api.POST("/:messageId/channel-message-id", ctrl.UpdateChannelMessageID)
		api.PATCH("/:messageId/status", ctrl.UpdateStatus)
		api.POST("/:messageId/reactions", ctrl.ToggleReaction)
		api.POST("/:messageId/reactions/set", ctrl.SetReaction)
	}
}

func (h *MessageController) canRead(c *gin.Context, conversation string) bool {
	user := c.GetHeader("X-User-Id")
	// Internal service calls are on the private network, not via the authenticated gateway.
	if user == "" || h.visibility != nil && h.visibility(c.Request.Context(), c.GetHeader("X-Tenant-Id"), user, conversation) {
		return true
	}
	c.AbortWithStatus(http.StatusNotFound)
	return false
}

func (h *MessageController) SendMessage(c *gin.Context) {
	var req dto.SendMessageRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "Dữ liệu tin nhắn không hợp lệ", err)
		return
	}

	if req.AttachmentUploadTokens != nil {
		h.sendVerifiedChatAttachments(c, req)
		return
	}
	if containsPrivateChatAttachments(req.Attachments) {
		c.JSON(http.StatusBadRequest, gin.H{"message": "Chat upload tokens are required for private attachments."})
		return
	}
	// Requests through the gateway carry the signed-in agent. Their reply preview is rebuilt from the stored
	// original. While upload grants are enabled they may not name stored files directly (plan 5.6); with
	// grants disabled the legacy upload is the only way for an agent to send a file.
	agentTenant := strings.TrimSpace(c.GetHeader("X-Tenant-Id"))
	if strings.TrimSpace(c.GetHeader("X-User-Id")) != "" {
		if h.chatUploads != nil && clientSuppliedFiles(req.Attachments) {
			c.JSON(http.StatusBadRequest, gin.H{"message": "Upload files with attachment upload tokens."})
			return
		}
		if req.Reply != nil && agentTenant != "" {
			reply, ok := h.serverReply(c, agentTenant, req.ConversationID, req.Reply.OriginalMessageID,
				req.IsInternal || req.Direction == domain.DirectionInternal)
			if !ok {
				return
			}
			req.Reply = &reply
		}
	}
	msg := req.ToDomain()
	if agentTenant != "" {
		msg.TenantID = agentTenant
	}
	res, err := h.service.SendMessage(c.Request.Context(), msg)
	if err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi gửi tin nhắn", err)
		return
	}

	response.Created(c, res)
}

func (h *MessageController) GetMessages(c *gin.Context) {
	conversationID := c.Param("conversationId")
	if !h.canRead(c, conversationID) {
		return
	}
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	beforeID := c.Query("before_id")
	if beforeID == "" {
		beforeID = c.Query("beforeId")
	}

	msgPage, err := h.service.GetConversationMessages(c.Request.Context(), conversationID, limit, beforeID)
	if err != nil {
		log.Printf("message history query failed conversation_id=%s audience=agent limit=%d before_id=%q error=%v",
			conversationID, limit, beforeID, err)
		response.Error(c, http.StatusInternalServerError, "Lỗi khi lấy lịch sử tin nhắn", err)
		return
	}

	response.Success(c, msgPage)
}

func (h *MessageController) GetMessagesByContact(c *gin.Context) {
	conversationID := c.Param("conversationId")
	if !h.canRead(c, conversationID) {
		return
	}
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	beforeID := c.Query("before_id")
	if beforeID == "" {
		beforeID = c.Query("beforeId")
	}

	msgPage, err := h.service.GetConversationMessagesByContact(c.Request.Context(), conversationID, limit, beforeID)
	if err != nil {
		log.Printf("message history query failed conversation_id=%s audience=customer limit=%d before_id=%q error=%v",
			conversationID, limit, beforeID, err)
		response.Error(c, http.StatusInternalServerError, "Lỗi khi lấy lịch sử tin nhắn", err)
		return
	}

	response.Success(c, msgPage)
}

func (h *MessageController) GetByID(c *gin.Context) {
	messageID := c.Param("messageId")
	if messageID == "" {
		response.Error(c, http.StatusBadRequest, "messageId là bắt buộc", nil)
		return
	}

	msg, err := h.service.FindByID(c.Request.Context(), messageID)
	if err != nil {
		response.Error(c, http.StatusNotFound, "Không tìm thấy tin nhắn", err)
		return
	}

	if msg != nil && h.canRead(c, msg.ConversationID) {
		response.Success(c, msg)
	}
}

func (h *MessageController) GetByChannelMessageID(c *gin.Context) {
	tenantID := c.Query("tenant_id")
	if tenantID == "" {
		tenantID = c.Query("tenantId")
	}
	channelMessageID := c.Query("channel_message_id")
	if channelMessageID == "" {
		channelMessageID = c.Query("channelMessageId")
	}
	if tenantID == "" || channelMessageID == "" {
		response.Error(c, http.StatusBadRequest, "tenant_id và channel_message_id là bắt buộc", nil)
		return
	}

	msg, err := h.service.FindByChannelMessageID(c.Request.Context(), tenantID, channelMessageID)
	if err != nil {
		response.Error(c, http.StatusNotFound, "Không tìm thấy tin nhắn", err)
		return
	}

	if msg != nil && h.canRead(c, msg.ConversationID) {
		response.Success(c, msg)
	}
}

func (h *MessageController) UpdateChannelMessageID(c *gin.Context) {
	messageID := c.Param("messageId")
	var req struct {
		ChannelMessageID string `json:"channel_message_id" binding:"required"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "channel_message_id không hợp lệ", err)
		return
	}

	if err := h.service.UpdateChannelMessageID(c.Request.Context(), messageID, req.ChannelMessageID); err != nil {
		response.Error(c, http.StatusInternalServerError, "Lỗi khi cập nhật channel_message_id", err)
		return
	}

	response.Success(c, gin.H{
		"message_id":         messageID,
		"channel_message_id": req.ChannelMessageID,
	})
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
		SenderType string `json:"sender_type"`
		Source     string `json:"source"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "dữ liệu không hợp lệ", err)
		return
	}

	reaction := domain.Reaction{
		Emoji:      req.Emoji,
		UserID:     req.UserID,
		UserName:   req.UserName,
		UserAvatar: req.UserAvatar,
		CreatedAt:  time.Now().UTC(),
	}
	reactions, conversationID, err := h.service.ToggleReaction(c.Request.Context(), messageID, reaction, req.SenderType, req.Source)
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

func (h *MessageController) SetReaction(c *gin.Context) {
	messageID := c.Param("messageId")
	var req struct {
		Emoji      string `json:"emoji" binding:"required"`
		UserID     string `json:"user_id" binding:"required"`
		UserAvatar string `json:"user_avatar"`
		UserName   string `json:"user_name"`
		Action     string `json:"action"`
		SenderType string `json:"sender_type"`
		Source     string `json:"source"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Error(c, http.StatusBadRequest, "dữ liệu không hợp lệ", err)
		return
	}

	remove := req.Action == "unreact" || req.Action == "remove"
	reaction := domain.Reaction{
		Emoji:      req.Emoji,
		UserID:     req.UserID,
		UserName:   req.UserName,
		UserAvatar: req.UserAvatar,
		CreatedAt:  time.Now().UTC(),
	}
	reactions, conversationID, err := h.service.SetReaction(c.Request.Context(), messageID, reaction, remove, req.SenderType, req.Source)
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
