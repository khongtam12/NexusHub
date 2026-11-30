package http

import (
	"crypto/subtle"
	"net/http"
	"os"
	"strings"

	"github.com/gin-gonic/gin"
)

func (h *MessageController) rememberPrivatePart(c *gin.Context) {
	token := os.Getenv("STORAGE_INTERNAL_TOKEN")
	if strings.TrimSpace(token) == "" || token == "desk-internal-storage-token" ||
		token == "replace-with-a-long-random-service-token" ||
		subtle.ConstantTimeCompare([]byte(token), []byte(c.GetHeader("X-Internal-Service-Token"))) != 1 {
		c.Status(http.StatusForbidden)
		return
	}
	var part struct {
		Tenant       string `json:"tenant_id" binding:"required,max=64"`
		Conversation string `json:"conversation_id" binding:"required,max=64"`
		MID          string `json:"channel_message_id" binding:"required,max=1024"`
	}
	c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, 4096)
	if err := c.ShouldBindJSON(&part); err != nil {
		c.Status(http.StatusBadRequest)
		return
	}
	prefix, channel, mid := splitProviderMID(part.MID)
	if (prefix != "facebook" && prefix != "instagram") || channel == "" || mid == "" || strings.ContainsAny(part.MID, " \t\r\n") {
		c.Status(http.StatusBadRequest)
		return
	}
	matched, err := h.service.RememberPrivatePart(c.Request.Context(), c.Param("messageId"), part.Tenant, part.Conversation, part.MID)
	switch {
	case err != nil:
		c.Status(http.StatusInternalServerError)
	case !matched:
		c.Status(http.StatusNotFound)
	default:
		c.Status(http.StatusNoContent)
	}
}

func splitProviderMID(value string) (string, string, string) {
	prefix, suffix, _ := strings.Cut(value, ":")
	channel, mid, _ := strings.Cut(suffix, ":")
	return prefix, channel, mid
}
