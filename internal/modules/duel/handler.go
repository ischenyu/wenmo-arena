// Package duel owns local face-to-face matches.
package duel

import (
	"net/http"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/modes"
	"wenmo-arena/internal/store"
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	face := api.Group("/face-to-face", h.deps.RequireAuth())
	face.POST("", h.deps.RateLimit("face", 40, 10*time.Minute), h.startOnline)
	face.POST("/local", h.deps.RateLimit("face-local", 60, 10*time.Minute), h.startLocal)
	face.GET("/:id", h.get)
	face.POST("/:id/answer", h.answer)
	face.POST("/:id/ready", h.ready)
}

type faceStartRequest struct {
	OpponentUsername string `json:"opponentUsername"`
	OpponentPassword string `json:"opponentPassword"`
	OpponentNickname string `json:"opponentNickname"`
	modes.FilterRequest
}

func validateOpponent(c *gin.Context, h *Handler, username, password string, hostID int64) (models.User, string) {
	opponent, err := h.deps.Store.GetUserByUsername(c.Request.Context(), auth.NormalizeUsername(username))
	if err != nil || !auth.CheckPassword(opponent.PasswordHash, password) {
		return models.User{}, "对手账号或密码不正确"
	}
	if opponent.Status != "active" {
		return models.User{}, "对手账号已被停用"
	}
	if opponent.ID == hostID {
		return models.User{}, "不能和自己 PK"
	}
	return opponent.User, ""
}

func normalizePerPlayer(v int) int {
	if v < 4 {
		return 6
	}
	if v > 10 {
		return 10
	}
	return v
}

func (h *Handler) begin(c *gin.Context, host, guest models.User, req faceStartRequest) {
	perPlayer := normalizePerPlayer(req.Rounds)
	questions, err := h.deps.Store.PickQuestions(c.Request.Context(), req.Filter(perPlayer*2))
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if len(questions) < 2 {
		httpx.Abort(c, http.StatusBadRequest, "题目不够，至少需要 2 道题")
		return
	}
	ids := make([]int64, 0, len(questions))
	assignments := make([]int64, 0, len(questions))
	for i, q := range questions {
		ids = append(ids, q.ID)
		if i%2 == 0 {
			assignments = append(assignments, host.ID)
		} else {
			assignments = append(assignments, guest.ID)
		}
	}
	token := auth.RandomToken(24)
	match, err := h.deps.Store.CreateFaceMatch(c.Request.Context(), host.ID, guest.ID, token, ids, assignments)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	state, err := h.state(c, &match)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	state["guestToken"] = token
	c.JSON(http.StatusCreated, state)
}

func (h *Handler) startOnline(c *gin.Context) {
	host := httpx.CurrentUser(c)
	var req faceStartRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	guest, msg := validateOpponent(c, h, req.OpponentUsername, req.OpponentPassword, host.ID)
	if msg != "" {
		httpx.Abort(c, http.StatusUnauthorized, msg)
		return
	}
	h.begin(c, *host, guest, req)
}

func (h *Handler) startLocal(c *gin.Context) {
	host := httpx.CurrentUser(c)
	var req faceStartRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	nickname := strings.TrimSpace(req.OpponentNickname)
	if nickname == "" {
		nickname = "玩家二"
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "玩家二昵称需为 2-24 个字符")
		return
	}
	hash, err := auth.HashPassword(auth.RandomToken(24))
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "创建玩家二失败")
		return
	}
	var guest models.User
	for i := 0; i < 5; i++ {
		username := "guest_" + auth.RandomToken(6)
		guest, err = h.deps.Store.CreateGuestUser(c.Request.Context(), username, nickname, hash)
		if err == nil {
			break
		}
		if err != store.ErrConflict {
			httpx.StoreError(c, err)
			return
		}
	}
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "创建玩家二失败，请重试")
		return
	}
	h.begin(c, *host, guest, req)
}

func (h *Handler) get(c *gin.Context) {
	host := httpx.CurrentUser(c)
	match, err := h.deps.Store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	state, err := h.state(c, &match)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, state)
}

func (h *Handler) ready(c *gin.Context) {
	host := httpx.CurrentUser(c)
	var req struct {
		GuestToken string `json:"guestToken"`
	}
	_ = c.ShouldBindJSON(&req)
	m, err := h.deps.Store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	side := "host"
	playerID := m.HostUserID
	if req.GuestToken != "" {
		if req.GuestToken != m.GuestToken {
			httpx.Abort(c, http.StatusForbidden, "玩家二身份校验失败")
			return
		}
		side = "guest"
		playerID = m.GuestUserID
	}
	// Keep "next question" idempotent: if the match ended or this player has
	// already answered everything, just return the current state without
	// resetting timers or surfacing a 404.
	if m.Status == "playing" {
		if _, ok := nextQuestion(&m, playerID); ok {
			if _, err := h.deps.Store.ReadyFaceSide(c.Request.Context(), m.ID, host.ID, side); err != nil {
				httpx.StoreError(c, err)
				return
			}
			if m, err = h.deps.Store.GetFaceMatch(c.Request.Context(), m.ID, host.ID); err != nil {
				httpx.StoreError(c, err)
				return
			}
		}
	}
	state, err := h.state(c, &m)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, state)
}
