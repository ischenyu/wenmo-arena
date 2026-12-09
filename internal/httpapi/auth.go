package httpapi

import (
	"context"
	"net/http"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/store"
)

type credentialsRequest struct {
	Username string `json:"username" binding:"required"`
	Password string `json:"password" binding:"required"`
	Nickname string `json:"nickname"`
}

func (a *API) register(c *gin.Context) {
	var req credentialsRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "请填写完整的注册信息")
		return
	}
	username := auth.NormalizeUsername(req.Username)
	if err := auth.ValidateUsername(username); err != nil {
		abort(c, http.StatusBadRequest, err.Error())
		return
	}
	if err := auth.ValidatePassword(req.Password); err != nil {
		abort(c, http.StatusBadRequest, err.Error())
		return
	}
	nickname := strings.TrimSpace(req.Nickname)
	if nickname == "" {
		nickname = username
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		abort(c, http.StatusBadRequest, err.Error())
		return
	}
	hash, err := auth.HashPassword(req.Password)
	if err != nil {
		abort(c, http.StatusInternalServerError, "密码处理失败")
		return
	}
	u, err := a.store.CreateUser(c.Request.Context(), username, nickname, hash)
	if err != nil {
		if err == store.ErrConflict {
			abort(c, http.StatusConflict, "该用户名已被占用")
			return
		}
		writeStoreError(c, err)
		return
	}
	token, exp, err := a.auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		abort(c, http.StatusInternalServerError, "签发登录凭证失败")
		return
	}
	c.JSON(http.StatusCreated, gin.H{
		"token":     token,
		"expiresAt": exp,
		"user":      u,
	})
}

func (a *API) guest(c *gin.Context) {
	var req struct {
		Nickname string `json:"nickname"`
	}
	_ = c.ShouldBindJSON(&req)
	nickname := strings.TrimSpace(req.Nickname)
	if nickname == "" {
		nickname = "访客" + strings.ToUpper(auth.RandomToken(2))
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		abort(c, http.StatusBadRequest, err.Error())
		return
	}
	hash, err := auth.HashPassword(auth.RandomToken(24))
	if err != nil {
		abort(c, http.StatusInternalServerError, "访客身份创建失败")
		return
	}
	var u models.User
	for i := 0; i < 5; i++ {
		username := "guest_" + auth.RandomToken(6)
		u, err = a.store.CreateGuestUser(c.Request.Context(), username, nickname, hash)
		if err == nil {
			break
		}
		if err != store.ErrConflict {
			writeStoreError(c, err)
			return
		}
	}
	if err != nil {
		abort(c, http.StatusInternalServerError, "访客身份创建失败，请重试")
		return
	}
	token, exp, err := a.auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		abort(c, http.StatusInternalServerError, "签发访客凭证失败")
		return
	}
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = a.store.CleanupGuests(ctx)
	}()
	c.JSON(http.StatusCreated, gin.H{
		"token": token, "expiresAt": exp, "user": u, "guest": true,
	})
}

func (a *API) login(c *gin.Context) {
	var req credentialsRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "请输入用户名和密码")
		return
	}
	username := auth.NormalizeUsername(req.Username)
	u, err := a.store.GetUserByUsername(c.Request.Context(), username)
	if err != nil {
		auth.DummyPasswordCheck(req.Password)
		abort(c, http.StatusUnauthorized, "用户名或密码不正确")
		return
	}
	if !auth.CheckPassword(u.PasswordHash, req.Password) {
		abort(c, http.StatusUnauthorized, "用户名或密码不正确")
		return
	}
	if u.Status != "active" {
		msg := "账号已被停用，请联系管理员"
		if u.BanReason != "" {
			msg += "：" + u.BanReason
		}
		abort(c, http.StatusForbidden, msg)
		return
	}
	token, exp, err := a.auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		abort(c, http.StatusInternalServerError, "签发登录凭证失败")
		return
	}
	_ = a.store.TouchLogin(c.Request.Context(), u.ID)
	u.PasswordHash = ""
	c.JSON(http.StatusOK, gin.H{
		"token":     token,
		"expiresAt": exp,
		"user":      u.User,
	})
}

func (a *API) me(c *gin.Context) {
	u := currentUser(c)
	c.JSON(http.StatusOK, gin.H{"user": u})
}

func (a *API) logout(c *gin.Context) {
	c.JSON(http.StatusOK, gin.H{"ok": true})
}

func (a *API) wsTicket(c *gin.Context) {
	u := currentUser(c)
	if u == nil {
		abort(c, http.StatusUnauthorized, "请先登录")
		return
	}
	ticket, exp, err := a.auth.IssueWSTicket(u.ID, u.Username, u.Role)
	if err != nil {
		abort(c, http.StatusInternalServerError, "生成连接票据失败")
		return
	}
	c.JSON(http.StatusOK, gin.H{
		"ticket":    ticket,
		"expiresAt": exp,
		"wsPath":    "/ws",
		"now":       time.Now().UnixMilli(),
	})
}

func (a *API) voiceICE(c *gin.Context) {
	servers := make([]gin.H, 0, len(a.cfg.STUNURLs)+1)
	if len(a.cfg.STUNURLs) > 0 {
		servers = append(servers, gin.H{"urls": a.cfg.STUNURLs})
	}
	if a.cfg.TURNURL != "" {
		servers = append(servers, gin.H{
			"urls":       []string{a.cfg.TURNURL},
			"username":   a.cfg.TURNUsername,
			"credential": a.cfg.TURNCredential,
		})
	}
	c.JSON(http.StatusOK, gin.H{"iceServers": servers, "relayFallback": true})
}

func (a *API) updateProfile(c *gin.Context) {
	u := currentUser(c)
	var req struct {
		Nickname string `json:"nickname"`
		Avatar   string `json:"avatar"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if err := auth.ValidateNickname(req.Nickname); err != nil {
		abort(c, http.StatusBadRequest, err.Error())
		return
	}
	if len(req.Avatar) > 512 {
		abort(c, http.StatusBadRequest, "头像地址过长")
		return
	}
	updated, err := a.store.UpdateProfile(c.Request.Context(), u.ID, strings.TrimSpace(req.Nickname), req.Avatar)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"user": updated})
}

func (a *API) history(c *gin.Context) {
	u := currentUser(c)
	items, err := a.store.MatchHistory(c.Request.Context(), u.ID, 30)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (a *API) publicConfig(c *gin.Context) {
	c.JSON(http.StatusOK, gin.H{
		"appName":             "语文大比拼",
		"tagline":             "和朋友一起，把语文玩明白",
		"minPlayers":          a.cfg.GameMinPlayers,
		"maxPlayers":          a.cfg.GameMaxPlayers,
		"defaultRounds":       a.cfg.DefaultRounds,
		"defaultSeconds":      a.cfg.DefaultSeconds,
		"stunUrls":            a.cfg.STUNURLs,
		"serverTime":          time.Now().UnixMilli(),
		"voiceRelayAvailable": a.cfg.RealtimeEnabled,
		"realtimeEnabled":     a.cfg.RealtimeEnabled,
		"deployment":          deploymentName(a.cfg),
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

func (a *API) health(c *gin.Context) {
	ctx, cancel := contextWithTimeout(c, 2*time.Second)
	defer cancel()
	if err := a.store.Health(ctx); err != nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"status": "unhealthy", "database": "down"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"status": "ok", "database": "up", "online": a.hub.OnlineCount()})
}

func (a *API) meta(c *gin.Context) {
	meta, err := a.store.Meta(c.Request.Context())
	if err != nil {
		writeStoreError(c, err)
		return
	}
	meta["online"] = int64(a.hub.OnlineCount())
	c.JSON(http.StatusOK, gin.H{
		"works":     meta["works"],
		"questions": meta["questions"],
		"players":   meta["players"],
		"matches":   meta["matches"],
		"online":    meta["online"],
	})
}

func (a *API) books(c *gin.Context) {
	items, err := a.store.Books(c.Request.Context())
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (a *API) questionTypes(c *gin.Context) {
	items, err := a.store.QuestionTypes(c.Request.Context())
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (a *API) leaderboard(c *gin.Context) {
	limit := parsePositiveInt(c.Query("limit"), 20, 1, 100)
	items, err := a.store.Leaderboard(c.Request.Context(), limit)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}
