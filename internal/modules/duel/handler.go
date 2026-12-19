// Package duel exposes the REST compatibility layer for face-to-face matches.
package duel

import (
	"net/http"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/gameplay"
	"wenmo-arena/internal/httpx"
)

type Handler struct {
	deps *httpx.Deps
	svc  *gameplay.Service
}

func New(deps *httpx.Deps) *Handler {
	return &Handler{deps: deps, svc: gameplay.New(deps.Store, deps.Auth, deps.Config)}
}

func (h *Handler) Register(api *gin.RouterGroup) {
	face := api.Group("/face-to-face", h.deps.RequireAuth())
	face.POST("", h.deps.RateLimit("face", 40, 10*time.Minute), h.startOnline)
	face.POST("/local", h.deps.RateLimit("face-local", 60, 10*time.Minute), h.startLocal)
	face.GET("/:id", h.get)
	face.POST("/:id/answer", h.answer)
	face.POST("/:id/ready", h.ready)
}

func (h *Handler) startOnline(c *gin.Context) {
	var req gameplay.FaceOnlineRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	data, err := h.svc.StartFaceOnline(c.Request.Context(), httpx.CurrentUser(c), req, c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusCreated, data)
}

func (h *Handler) startLocal(c *gin.Context) {
	var req gameplay.FaceLocalRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	data, err := h.svc.StartFaceLocal(c.Request.Context(), httpx.CurrentUser(c), req, c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusCreated, data)
}

func (h *Handler) get(c *gin.Context) {
	data, err := h.svc.GetFace(c.Request.Context(), httpx.CurrentUser(c).ID, c.Param("id"), c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}

func (h *Handler) answer(c *gin.Context) {
	var req gameplay.FaceAnswerRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "答案格式不正确")
		return
	}
	data, err := h.svc.AnswerFace(c.Request.Context(), httpx.CurrentUser(c), c.Param("id"), req, c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}

func (h *Handler) ready(c *gin.Context) {
	var req struct {
		GuestToken string `json:"guestToken"`
	}
	_ = c.ShouldBindJSON(&req)
	data, err := h.svc.ReadyFace(c.Request.Context(), httpx.CurrentUser(c).ID, c.Param("id"), req.GuestToken, c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}

func writeGameError(c *gin.Context, err error) {
	if re, ok := err.(*gameplay.RequestError); ok {
		httpx.Abort(c, re.Status, re.Msg)
		return
	}
	httpx.StoreError(c, err)
}
