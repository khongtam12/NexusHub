package response

import (
	"crypto/rand"
	"encoding/hex"
	"log"
	"net/http"

	"github.com/gin-gonic/gin"
)

type Response struct {
	Code    int         `json:"code"`
	Message string      `json:"message"`
	Data    interface{} `json:"data,omitempty"`
	Error   string      `json:"error,omitempty"`
}

type ErrorResponse struct {
	Code    string `json:"code"`
	Message string `json:"message"`
	TraceID string `json:"traceId"`
}

// Success returns 200 OK
func Success(c *gin.Context, data interface{}) {
	c.JSON(http.StatusOK, Response{
		Code:    http.StatusOK,
		Message: "Success",
		Data:    data,
	})
}

// Created returns 201 Created
func Created(c *gin.Context, data interface{}) {
	c.JSON(http.StatusCreated, Response{
		Code:    http.StatusCreated,
		Message: "Created successfully",
		Data:    data,
	})
}

// Error returns specified HTTP status code with error message
func Error(c *gin.Context, statusCode int, message string, err error) {
	traceID := newTraceID()
	if err != nil {
		log.Printf("request failed traceId=%s status=%d path=%s error=%v", traceID, statusCode, c.Request.URL.Path, err)
	}
	code := "REQUEST_REJECTED"
	if statusCode >= http.StatusInternalServerError {
		code = "INTERNAL_ERROR"
		message = "An unexpected error occurred. Please try again."
	}
	c.Header("X-Trace-Id", traceID)
	c.JSON(statusCode, ErrorResponse{
		Code:    code,
		Message: message,
		TraceID: traceID,
	})
}

func newTraceID() string {
	bytes := make([]byte, 16)
	if _, err := rand.Read(bytes); err != nil {
		return "trace-unavailable"
	}
	return hex.EncodeToString(bytes)
}
