// Package system exposes runtime metadata and read-only site information.
package system

import (
	"net/http"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/buildinfo"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/httpx"
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	api.GET("/health", h.health)
	api.GET("/meta", h.meta)
	api.GET("/config", h.publicConfig)
	api.GET("/announcements", h.publicAnnouncements)
	api.GET("/leaderboard", h.leaderboard)
}

func (h *Handler) publicConfig(c *gin.Context) {
	cfg := h.deps.Config
	c.Header("Cache-Control", "no-store")
	c.JSON(http.StatusOK, gin.H{
		"appName":             "语文大比拼",
		"version":             cfg.BuildVersion,
		"buildVersion":        cfg.BuildVersion,
		"gitCommit":           buildinfo.Commit,
		"gitCommitShort":      buildinfo.CommitShort,
		"gitCommitDate":       buildinfo.CommitDate,
		"releases":            buildinfo.Releases(),
		"buildId":             h.deps.BuildID,
		"tagline":             "和朋友一起，把语文玩明白",
		"minPlayers":          cfg.GameMinPlayers,
		"maxPlayers":          cfg.GameMaxPlayers,
		"defaultRounds":       cfg.DefaultRounds,
		"defaultSeconds":      cfg.DefaultSeconds,
		"stunUrls":            cfg.STUNURLs,
		"serverTime":          time.Now().UnixMilli(),
		"voiceRelayAvailable": cfg.RealtimeEnabled,
		"realtimeEnabled":     cfg.RealtimeEnabled,
		"oauthEnabled":        cfg.OAuthEnabled(),
		"oauthProviderName":   cfg.OAuthProviderName,
		"deployment":          deploymentName(cfg),
		"music": gin.H{
			"lobby": "/audio/lobby.wav",
			"game":  "/audio/game.wav",
		},
	})
}

func deploymentName(cfg *config.Config) string {
	if cfg.Vercel {
		return "vercel"
	}
	return "selfhosted"
}

func (h *Handler) health(c *gin.Context) {
	ctx, cancel := httpx.ContextWithTimeout(c, 2*time.Second)
	defer cancel()
	if err := h.deps.Store.Health(ctx); err != nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"status": "unhealthy", "database": "down"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"status": "ok", "database": "up", "online": h.deps.Online()})
}

func (h *Handler) meta(c *gin.Context) {
	meta, err := h.deps.Store.Meta(c.Request.Context())
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	meta["online"] = int64(h.deps.Online())
	c.JSON(http.StatusOK, gin.H{
		"works":     meta["works"],
		"questions": meta["questions"],
		"players":   meta["players"],
		"matches":   meta["matches"],
		"online":    meta["online"],
	})
}

func (h *Handler) publicAnnouncements(c *gin.Context) {
	items, err := h.deps.Store.Announcements(c.Request.Context(), true, 10)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (h *Handler) leaderboard(c *gin.Context) {
	limit := httpx.PositiveInt(c.Query("limit"), 20, 1, 100)
	items, err := h.deps.Store.Leaderboard(c.Request.Context(), limit, h.deps.Config.LeaderboardMinGames)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	for i := range items {
		if h.deps.Geo != nil {
			items[i].IPLocation = h.deps.Geo.Lookup(items[i].LastIP)
		}
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}
