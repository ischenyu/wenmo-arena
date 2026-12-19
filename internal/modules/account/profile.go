package account

import (
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
)

func (h *Handler) updateProfile(c *gin.Context) {
	u := httpx.CurrentUser(c)
	var req struct {
		Nickname string `json:"nickname"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if err := auth.ValidateNickname(req.Nickname); err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	// Avatars may only be changed through the upload endpoint. Any client
	// supplied avatar field is ignored to prevent external URL injection.
	updated, err := h.deps.Store.UpdateProfile(c.Request.Context(), u.ID, strings.TrimSpace(req.Nickname))
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	h.deps.RememberUserIP(c, &updated)
	h.deps.Activity(c, &updated, models.ActivityEvent{EventType: "profile_update"})
	c.JSON(http.StatusOK, gin.H{"user": updated})
}

func (h *Handler) publicUser(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	u, err := h.deps.Store.GetUserByID(c.Request.Context(), id)
	if err != nil || u.IsGuest || u.Status != "active" {
		httpx.Abort(c, http.StatusNotFound, "用户不存在或已停用")
		return
	}
	history, err := h.deps.Store.MatchHistory(c.Request.Context(), id, 10)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if h.deps.Geo != nil {
		u.IPLocation = h.deps.Geo.Lookup(u.LastIP)
	}
	c.JSON(http.StatusOK, models.PublicProfile{
		User: models.PublicUser{
			ID: u.ID, Username: u.Username, Nickname: u.Nickname, Avatar: u.Avatar,
			Background: u.Background, IPLocation: u.IPLocation, TotalScore: u.TotalScore, GamesPlayed: u.GamesPlayed,
			Wins: u.Wins, CreatedAt: u.CreatedAt,
		},
		History: history,
	})
}

func (h *Handler) history(c *gin.Context) {
	u := httpx.CurrentUser(c)
	items, err := h.deps.Store.MatchHistory(c.Request.Context(), u.ID, 30)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}
