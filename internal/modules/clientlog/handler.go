// Package clientlog 接收客户端上报的错误日志，供管理后台排查故障。
package clientlog

import (
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
)

const (
	maxBodyBytes    = 64 << 10
	maxStackChars   = 20000
	maxMessageChars = 1000
	maxContextBytes = 8 << 10
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	api.POST("/client-logs", h.deps.RateLimit("client-logs", 30, time.Minute), h.report)
}

type reportRequest struct {
	DeviceID    string         `json:"deviceId"`
	Platform    string         `json:"platform"`
	AppVersion  string         `json:"appVersion"`
	OSVersion   string         `json:"osVersion"`
	DeviceModel string         `json:"deviceModel"`
	Level       string         `json:"level"`
	Kind        string         `json:"kind"`
	Message     string         `json:"message"`
	StackTrace  string         `json:"stackTrace"`
	Context     map[string]any `json:"context"`
	OccurredAt  string         `json:"occurredAt"`
}

type normalizedReport struct {
	DeviceID    string
	Platform    string
	AppVersion  string
	OSVersion   string
	DeviceModel string
	Level       string
	Kind        string
	Message     string
	StackTrace  string
	Context     map[string]any
	OccurredAt  time.Time
}

func truncateRunes(value string, max int) string {
	if max <= 0 || utf8.RuneCountInString(value) <= max {
		return value
	}
	runes := []rune(value)
	return string(runes[:max])
}

func normalizeReport(req reportRequest, now time.Time) (normalizedReport, error) {
	message := strings.TrimSpace(req.Message)
	stack := strings.TrimSpace(req.StackTrace)
	if message == "" && stack == "" {
		return normalizedReport{}, errors.New("缺少错误信息")
	}
	if message == "" {
		firstLine := stack
		if idx := strings.IndexByte(firstLine, '\n'); idx >= 0 {
			firstLine = firstLine[:idx]
		}
		message = firstLine
	}
	level := strings.ToLower(strings.TrimSpace(req.Level))
	switch level {
	case "fatal", "error", "warn", "info":
	default:
		level = "error"
	}
	platform := strings.ToLower(strings.TrimSpace(req.Platform))
	if platform == "" {
		platform = "android"
	}
	kind := strings.ToLower(strings.TrimSpace(req.Kind))
	if kind == "" {
		kind = "exception"
	}
	occurred := now
	if raw := strings.TrimSpace(req.OccurredAt); raw != "" {
		if parsed, err := time.Parse(time.RFC3339Nano, raw); err == nil {
			if !parsed.After(now) {
				occurred = parsed
			}
		}
	}
	context := sanitizeContext(req.Context)
	return normalizedReport{
		DeviceID:    truncateRunes(strings.TrimSpace(req.DeviceID), 128),
		Platform:    truncateRunes(platform, 20),
		AppVersion:  truncateRunes(strings.TrimSpace(req.AppVersion), 32),
		OSVersion:   truncateRunes(strings.TrimSpace(req.OSVersion), 128),
		DeviceModel: truncateRunes(strings.TrimSpace(req.DeviceModel), 128),
		Level:       level,
		Kind:        truncateRunes(kind, 32),
		Message:     truncateRunes(message, maxMessageChars),
		StackTrace:  truncateRunes(stack, maxStackChars),
		Context:     context,
		OccurredAt:  occurred,
	}, nil
}

func sanitizeContext(input map[string]any) map[string]any {
	if len(input) == 0 {
		return map[string]any{}
	}
	encoded, err := json.Marshal(input)
	if err != nil {
		return map[string]any{}
	}
	if len(encoded) > maxContextBytes {
		return map[string]any{"truncated": true, "size": len(encoded)}
	}
	return input
}

func (h *Handler) optionalUser(c *gin.Context) *int64 {
	raw := httpx.TrimBearer(c.GetHeader("Authorization"))
	if raw == "" || h.deps.Auth == nil {
		return nil
	}
	claims, err := h.deps.Auth.ParseAccessToken(raw)
	if err != nil {
		return nil
	}
	user, err := h.deps.Store.GetUserByID(c.Request.Context(), claims.UserID)
	if err != nil || user.Status != "active" {
		return nil
	}
	id := user.ID
	return &id
}

func (h *Handler) report(c *gin.Context) {
	c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, maxBodyBytes)
	var req reportRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确或内容过大")
		return
	}
	now := time.Now()
	normalized, err := normalizeReport(req, now)
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	ip := c.ClientIP()
	log := models.ClientErrorLog{
		UserID:      h.optionalUser(c),
		DeviceID:    normalized.DeviceID,
		Platform:    normalized.Platform,
		AppVersion:  normalized.AppVersion,
		OSVersion:   normalized.OSVersion,
		DeviceModel: normalized.DeviceModel,
		Level:       normalized.Level,
		Kind:        normalized.Kind,
		Message:     normalized.Message,
		StackTrace:  normalized.StackTrace,
		Context:     normalized.Context,
		IP:          ip,
		OccurredAt:  normalized.OccurredAt,
	}
	if h.deps.Geo != nil {
		log.IPLocation = h.deps.Geo.Lookup(ip)
	}
	id, err := h.deps.Store.CreateClientErrorLog(c.Request.Context(), log)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, gin.H{"id": id})
}
