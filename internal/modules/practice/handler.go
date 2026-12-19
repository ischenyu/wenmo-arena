// Package practice exposes the REST compatibility layer for solo practice.
package practice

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
	group := api.Group("/practice", h.deps.RequireAuth())
	group.POST("", h.deps.RateLimit("practice", 60, 10*time.Minute), h.start)
	group.GET("/:id", h.get)
	group.POST("/:id/answer", h.answer)
}

func (h *Handler) start(c *gin.Context) {
	var req gameplay.ModeRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	data, err := h.svc.StartPractice(c.Request.Context(), httpx.CurrentUser(c), req, c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusCreated, data)
}

func (h *Handler) get(c *gin.Context) {
	data, err := h.svc.GetPractice(c.Request.Context(), httpx.CurrentUser(c), c.Param("id"), c.ClientIP())
	if err != nil {
		writeGameError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}

func (h *Handler) answer(c *gin.Context) {
	var req struct {
		QuestionID int64  `json:"questionId"`
		Index      *int   `json:"index"`
		Text       string `json:"text"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "答案格式不正确")
		return
	}
	data, err := h.svc.AnswerPractice(c.Request.Context(), httpx.CurrentUser(c), c.Param("id"), req, c.ClientIP())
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
