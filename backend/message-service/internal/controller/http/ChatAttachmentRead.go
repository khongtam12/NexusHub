package http

import (
	"context"
	"errors"
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"
	"iuh.fit/message-service/internal/chatattachment"
	"iuh.fit/message-service/internal/domain"
	"iuh.fit/message-service/pkg/response"
)

// maxBatchMessages bounds one batch read so opening a long history cannot fan out without limit.
const maxBatchMessages = 50

type chatReadService interface {
	SignAttachment(context.Context, string, domain.Attachment) (chatattachment.ReadGrant, error)
}

// attachmentURL identifies the attachment by ID and by position, because inbound channel media saved
// before v2 has no attachment ID. Reply previews copy the original's attachments, so the browser asks
// for the original message's links (reply.original_message_id) and matches them the same way.
type attachmentURL struct {
	ID    string `json:"id,omitempty"`
	Index int    `json:"index"`
	chatattachment.ReadGrant
}

type batchAttachmentURLRequest struct {
	MessageIDs []string `json:"message_ids" binding:"required"`
}

func (h *MessageController) readIdentity(c *gin.Context) (tenant, user string, ok bool) {
	c.Header("Cache-Control", "no-store")
	tenant = strings.TrimSpace(c.GetHeader("X-Tenant-Id"))
	user = strings.TrimSpace(c.GetHeader("X-User-Id"))
	if tenant == "" || user == "" {
		c.AbortWithStatus(http.StatusUnauthorized)
		return "", "", false
	}
	return tenant, user, true
}

// visibleMessage loads a message only if the caller may currently see its conversation. Visibility is
// checked at read time, so a reassigned conversation follows its new assignee, not the uploader.
func (h *MessageController) visibleMessage(ctx context.Context, tenant, user, id string,
	visible map[string]bool) *domain.Message {
	msg, err := h.service.FindByID(ctx, id)
	if err != nil || msg == nil || msg.TenantID != tenant || h.visibility == nil {
		return nil
	}
	allowed, checked := visible[msg.ConversationID]
	if !checked {
		allowed = h.visibility(ctx, tenant, user, msg.ConversationID)
		visible[msg.ConversationID] = allowed
	}
	if !allowed {
		return nil
	}
	return msg
}

// signMessage signs every readable attachment of a stored message. Keys are always taken from the
// saved message, never from the browser. An unreadable key (another tenant, an unverified legacy key,
// an unknown prefix) is skipped rather than failing the whole message.
func (h *MessageController) signMessage(ctx context.Context, tenant string, msg *domain.Message) ([]attachmentURL, error) {
	links := make([]attachmentURL, 0, len(msg.Attachments))
	for i, att := range msg.Attachments {
		if _, ok := chatattachment.ReadableKey(tenant, att); !ok {
			continue
		}
		if h.chatReads == nil {
			return nil, chatattachment.ErrUnavailable
		}
		if len(links) == chatattachment.MaxFilesPerMessage {
			break
		}
		grant, err := h.chatReads.SignAttachment(ctx, tenant, att)
		if errors.Is(err, chatattachment.ErrInvalid) {
			// Storage rejected the key, for example a legacy object that was never copied.
			continue
		}
		if err != nil {
			return nil, err
		}
		links = append(links, attachmentURL{ID: att.ID, Index: i, ReadGrant: grant})
	}
	return links, nil
}

func (h *MessageController) GetChatAttachmentURLs(c *gin.Context) {
	tenant, user, ok := h.readIdentity(c)
	if !ok {
		return
	}
	ctx := c.Request.Context()
	msg := h.visibleMessage(ctx, tenant, user, c.Param("messageId"), map[string]bool{})
	if msg == nil {
		c.AbortWithStatus(http.StatusNotFound)
		return
	}
	links, err := h.signMessage(ctx, tenant, msg)
	if err != nil {
		c.AbortWithStatus(http.StatusServiceUnavailable)
		return
	}
	response.Success(c, links)
}

// GetChatAttachmentURLsBatch signs links for several messages in one request. Messages the caller
// cannot see are left out of the result, so the response does not reveal whether they exist.
func (h *MessageController) GetChatAttachmentURLsBatch(c *gin.Context) {
	tenant, user, ok := h.readIdentity(c)
	if !ok {
		return
	}
	c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, 8192)
	var req batchAttachmentURLRequest
	if err := c.ShouldBindJSON(&req); err != nil || len(req.MessageIDs) == 0 || len(req.MessageIDs) > maxBatchMessages {
		c.AbortWithStatus(http.StatusBadRequest)
		return
	}
	ctx := c.Request.Context()
	visible := map[string]bool{}
	result := make(map[string][]attachmentURL, len(req.MessageIDs))
	for _, id := range req.MessageIDs {
		id = strings.TrimSpace(id)
		if id == "" {
			continue
		}
		if _, done := result[id]; done {
			continue
		}
		msg := h.visibleMessage(ctx, tenant, user, id, visible)
		if msg == nil {
			continue
		}
		links, err := h.signMessage(ctx, tenant, msg)
		if err != nil {
			c.AbortWithStatus(http.StatusServiceUnavailable)
			return
		}
		result[id] = links
	}
	response.Success(c, result)
}
