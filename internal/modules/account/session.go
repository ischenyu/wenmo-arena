package account

import (
	"net/http"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

func (h *Handler) wsTicket(c *gin.Context) {
	u := httpx.CurrentUser(c)
	if u == nil {
		httpx.Abort(c, http.StatusUnauthorized, "请先登录")
		return
	}
	ticket, exp, err := h.deps.Auth.IssueWSTicket(u.ID, u.Username, u.Role)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "生成连接票据失败")
		return
	}
	c.JSON(http.StatusOK, gin.H{
		"ticket": ticket, "expiresAt": exp, "wsPath": "/ws", "now": time.Now().UnixMilli(),
	})
}

func (h *Handler) voiceICE(c *gin.Context) {
	cfg := h.deps.Config
	servers := make([]gin.H, 0, len(cfg.STUNURLs)+1)
	if len(cfg.STUNURLs) > 0 {
		servers = append(servers, gin.H{"urls": cfg.STUNURLs})
	}
	if cfg.TURNURL != "" {
		servers = append(servers, gin.H{
			"urls": []string{cfg.TURNURL}, "username": cfg.TURNUsername, "credential": cfg.TURNCredential,
		})
	}
	c.JSON(http.StatusOK, gin.H{"iceServers": servers, "relayFallback": true})
}
