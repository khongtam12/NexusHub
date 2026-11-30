package http

import (
	"context"
	"errors"
	"net/http"
	"net/url"
	"strings"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/chatattachment"
	"iuh.fit/message-service/internal/conversationtenant"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/internal/dto"
	"iuh.fit/message-service/pkg/response"
)

type chatUploadService interface {
	Start(context.Context, chatattachment.Scope, chatattachment.File) (chatattachment.Grant, error)
	VerifyUploads(context.Context, chatattachment.Scope, []string) ([]domain.Attachment, error)
}

func newMessageController(svc domain.MessageService, visibility conversationtenant.Visibility) *MessageController {
	ctrl := &MessageController{service: svc, visibility: visibility, chatReplyAccess: conversationtenant.NewHTTPReplyAccess()}
	if storage := chatattachment.NewFromEnv(); storage != nil {
		ctrl.chatUploads = storage
	}
	if storage := chatattachment.NewReaderFromEnv(); storage != nil {
		ctrl.chatReads = storage
	}
	return ctrl
}

func (h *MessageController) chatUploadScope(c *gin.Context, conversation string) (chatattachment.Scope, string, bool) {
	scope := chatattachment.Scope{Tenant: strings.TrimSpace(c.GetHeader("X-Tenant-Id")),
		User: strings.TrimSpace(c.GetHeader("X-User-Id")), Conversation: conversation}
	if scope.Tenant == "" || scope.User == "" {
		c.AbortWithStatus(http.StatusUnauthorized)
		return scope, "", false
	}
	if h.chatUploads == nil || h.chatReplyAccess == nil {
		c.AbortWithStatus(http.StatusServiceUnavailable)
		return scope, "", false
	}
	memberID, status := h.chatReplyAccess(c.Request.Context(), scope.Tenant, scope.User, scope.Conversation)
	if status != http.StatusOK || memberID == "" {
		if status != http.StatusForbidden && status != http.StatusNotFound {
			status = http.StatusServiceUnavailable
		}
		c.AbortWithStatus(status)
		return scope, "", false
	}
	return scope, memberID, true
}

func (h *MessageController) StartChatUpload(c *gin.Context) {
	scope, _, ok := h.chatUploadScope(c, c.Param("conversationId"))
	if !ok {
		return
	}
	c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, 4096)
	var file chatattachment.File
	if err := c.ShouldBindJSON(&file); err != nil {
		c.AbortWithStatus(http.StatusBadRequest)
		return
	}
	grant, err := h.chatUploads.Start(c.Request.Context(), scope, file)
	if err != nil {
		writeChatUploadError(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	response.Created(c, grant)
}

func (h *MessageController) sendVerifiedChatAttachments(c *gin.Context, req dto.SendMessageRequest) {
	scope, memberID, ok := h.chatUploadScope(c, req.ConversationID)
	if !ok {
		return
	}
	internal := req.IsInternal || req.Direction == domain.DirectionInternal
	outbound := req.Direction == domain.DirectionOutbound && !req.IsInternal
	if !(internal || outbound) || req.MessageType != domain.MessageTypeMedia ||
		len(req.Attachments) != 0 || (req.TenantID != "" && req.TenantID != scope.Tenant) {
		writeChatUploadError(c, chatattachment.ErrInvalid)
		return
	}
	attachments, err := h.chatUploads.VerifyUploads(c.Request.Context(), scope, req.AttachmentUploadTokens)
	if err != nil {
		writeChatUploadError(c, err)
		return
	}
	msg := &domain.Message{TenantID: scope.Tenant, ConversationID: scope.Conversation,
		SenderID: memberID, SenderType: domain.SenderAgent, Direction: domain.DirectionOutbound,
		MessageType: domain.MessageTypeMedia, Content: req.Content, Attachments: attachments,
		DeliveryStatus: domain.DeliveryStatusPending}
	if internal {
		// Internal notes stay inside the workspace: they are never published to a channel.
		msg.Direction = domain.DirectionInternal
		msg.IsInternal = true
		msg.MentionedAgentIDs = req.MentionedAgentIDs
		msg.DeliveryStatus = domain.DeliveryStatusDelivered
	}
	if req.Reply != nil {
		reply, ok := h.serverReply(c, scope.Tenant, scope.Conversation, req.Reply.OriginalMessageID, internal)
		if !ok {
			return
		}
		msg.Reply = reply
	}
	created, err := h.service.SendMessage(c.Request.Context(), msg)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"message": "Could not create message."})
		return
	}
	response.Created(c, created)
}

// serverReply builds the quoted preview from the stored original, never from the browser's copy, so a
// reply cannot carry storage keys the agent made up. Only another internal note may quote an internal note.
func (h *MessageController) serverReply(c *gin.Context, tenant, conversation, originalID string,
	allowInternal bool) (domain.Reply, bool) {
	if strings.TrimSpace(originalID) == "" {
		c.AbortWithStatus(http.StatusBadRequest)
		return domain.Reply{}, false
	}
	original, err := h.service.FindByID(c.Request.Context(), originalID)
	if err != nil || original == nil || original.TenantID != tenant ||
		original.ConversationID != conversation ||
		(!allowInternal && (original.IsInternal || original.Direction == domain.DirectionInternal)) {
		c.AbortWithStatus(http.StatusNotFound)
		return domain.Reply{}, false
	}
	return domain.Reply{OriginalMessageID: original.ID, SenderID: original.SenderID,
		SenderName: original.SenderName, MessageType: string(original.MessageType), Content: original.Content,
		Attachments: original.Attachments}, true
}

// clientSuppliedFiles reports whether the request names stored objects itself. Agents must upload through
// attachment_upload_tokens so the server picks the key; only internal services may pass keys or URLs.
func clientSuppliedFiles(attachments []domain.Attachment) bool {
	for _, att := range attachments {
		if strings.TrimSpace(att.StorageKey) != "" || strings.TrimSpace(att.FileURL) != "" {
			return true
		}
	}
	return false
}

func containsPrivateChatAttachments(attachments []domain.Attachment) bool {
	for _, att := range attachments {
		if strings.HasPrefix(att.StorageKey, chatattachment.Prefix) || strings.HasPrefix(att.ID, chatattachment.Prefix) {
			return true
		}
		if parsed, err := url.Parse(att.FileURL); err == nil &&
			strings.Contains("/"+strings.TrimPrefix(parsed.Path, "/"), "/"+chatattachment.Prefix) {
			return true
		}
	}
	return false
}

func writeChatUploadError(c *gin.Context, err error) {
	if errors.Is(err, chatattachment.ErrInvalid) {
		c.JSON(http.StatusBadRequest, gin.H{"message": "Invalid attachment. Images (PNG, JPEG, WebP, GIF) may be up to 10 MiB and other supported files up to 25 MiB."})
		return
	}
	c.JSON(http.StatusServiceUnavailable, gin.H{"message": "Attachment storage is temporarily unavailable."})
}
