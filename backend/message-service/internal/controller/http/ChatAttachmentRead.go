package http

import (
	"context"
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/chatattachment"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/pkg/response"
)

type chatReadService interface {
	SignRead(context.Context, string, string) (chatattachment.ReadGrant, error)
}

type attachmentURL struct {
	ID string `json:"id"`
	chatattachment.ReadGrant
}

func (h *MessageController) GetChatAttachmentURLs(c *gin.Context) {
	c.Header("Cache-Control", "no-store")
	tenant := strings.TrimSpace(c.GetHeader("X-Tenant-Id"))
	user := strings.TrimSpace(c.GetHeader("X-User-Id"))
	if tenant == "" || user == "" {
		c.AbortWithStatus(http.StatusUnauthorized)
		return
	}
	ctx := c.Request.Context()
	msg, err := h.service.FindByID(ctx, c.Param("messageId"))
	if err != nil || msg == nil || msg.TenantID != tenant || msg.IsInternal ||
		msg.Direction != domain.DirectionOutbound || msg.SenderType != domain.SenderAgent ||
		h.visibility == nil || !h.visibility(ctx, tenant, user, msg.ConversationID) {
		c.AbortWithStatus(http.StatusNotFound)
		return
	}

	// Only derive keys from the stored message. No key or uploader ID is supplied by the browser.
	links := make([]attachmentURL, 0, 4)
	for _, att := range msg.Attachments {
		if att.ID == "" || !strings.HasPrefix(att.StorageKey, chatattachment.Prefix+tenant+"/") ||
			(att.MimeType != "image/png" && att.MimeType != "image/jpeg") {
			continue
		}
		if h.chatReads == nil || len(links) == 4 {
			c.AbortWithStatus(http.StatusServiceUnavailable)
			return
		}
		grant, err := h.chatReads.SignRead(ctx, tenant, att.StorageKey)
		if err != nil {
			c.AbortWithStatus(http.StatusServiceUnavailable)
			return
		}
		links = append(links, attachmentURL{ID: att.ID, ReadGrant: grant})
	}
	response.Success(c, links)
}
