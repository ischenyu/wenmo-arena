package account

import (
	"context"
	"log"
	"net/http"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/casdoor"
	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/store"
)

type credentialsRequest struct {
	Username string `json:"username" binding:"required"`
	Password string `json:"password" binding:"required"`
	Nickname string `json:"nickname"`
}

func (h *Handler) register(c *gin.Context) {
	var req credentialsRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "请填写完整的注册信息")
		return
	}
	username := auth.NormalizeUsername(req.Username)
	if err := auth.ValidateUsername(username); err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	if err := auth.ValidatePassword(req.Password); err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	nickname := strings.TrimSpace(req.Nickname)
	if nickname == "" {
		nickname = username
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	hash, err := auth.HashPassword(req.Password)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "密码处理失败")
		return
	}
	u, err := h.deps.Store.CreateUser(c.Request.Context(), username, nickname, hash)
	if err != nil {
		if err == store.ErrConflict {
			httpx.Abort(c, http.StatusConflict, "该用户名已被占用")
			return
		}
		httpx.StoreError(c, err)
		return
	}
	if h.deps.Config.CasdoorSyncEnabled() {
		if err := h.deps.Store.UpsertOAuthIdentity(c.Request.Context(), u.ID,
			h.deps.Config.OAuthIssuer, casdoor.Subject(u.ID), ""); err != nil {
			log.Printf("casdoor sync: link new user=%d: %v", u.ID, err)
		}
		if err := h.deps.Store.EnqueueCasdoorSync(c.Request.Context(), u.ID); err != nil {
			log.Printf("casdoor sync: enqueue new user=%d: %v", u.ID, err)
		}
	}
	h.deps.RememberUserIP(c, &u)
	h.deps.Activity(c, &u, models.ActivityEvent{EventType: "register"})
	token, exp, err := h.deps.Auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "签发登录凭证失败")
		return
	}
	c.JSON(http.StatusCreated, gin.H{"token": token, "expiresAt": exp, "user": u})
}

func (h *Handler) guest(c *gin.Context) {
	var req struct {
		Nickname string `json:"nickname"`
	}
	_ = c.ShouldBindJSON(&req)
	nickname := strings.TrimSpace(req.Nickname)
	if nickname == "" {
		nickname = "访客" + strings.ToUpper(auth.RandomToken(2))
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	hash, err := auth.HashPassword(auth.RandomToken(24))
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "访客身份创建失败")
		return
	}
	var u models.User
	for i := 0; i < 5; i++ {
		username := "guest_" + auth.RandomToken(6)
		u, err = h.deps.Store.CreateGuestUser(c.Request.Context(), username, nickname, hash)
		if err == nil {
			break
		}
		if err != store.ErrConflict {
			httpx.StoreError(c, err)
			return
		}
	}
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "访客身份创建失败，请重试")
		return
	}
	h.deps.RememberUserIP(c, &u)
	h.deps.Activity(c, &u, models.ActivityEvent{EventType: "register"})
	token, exp, err := h.deps.Auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "签发访客凭证失败")
		return
	}
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = h.deps.Store.CleanupGuests(ctx)
	}()
	c.JSON(http.StatusCreated, gin.H{"token": token, "expiresAt": exp, "user": u, "guest": true})
}

func (h *Handler) login(c *gin.Context) {
	var req credentialsRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "请输入用户名和密码")
		return
	}
	username := auth.NormalizeUsername(req.Username)
	u, err := h.deps.Store.GetUserByUsername(c.Request.Context(), username)
	if err != nil {
		auth.DummyPasswordCheck(req.Password)
		httpx.Abort(c, http.StatusUnauthorized, "用户名或密码不正确")
		return
	}
	if !auth.CheckPassword(u.PasswordHash, req.Password) {
		httpx.Abort(c, http.StatusUnauthorized, "用户名或密码不正确")
		return
	}
	if u.Status != "active" {
		msg := "账号已被停用，请联系管理员"
		if u.BanReason != "" {
			msg += "：" + u.BanReason
		}
		httpx.Abort(c, http.StatusForbidden, msg)
		return
	}
	token, exp, err := h.deps.Auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "签发登录凭证失败")
		return
	}
	ip := h.deps.ResolveUserIP(c, &u.User)
	u.LastIP = ip
	_ = h.deps.Store.TouchLogin(c.Request.Context(), u.ID, ip)
	h.deps.Activity(c, &u.User, models.ActivityEvent{EventType: "login"})
	u.PasswordHash = ""
	c.JSON(http.StatusOK, gin.H{"token": token, "expiresAt": exp, "user": u.User})
}

func (h *Handler) me(c *gin.Context) {
	c.JSON(http.StatusOK, gin.H{"user": httpx.CurrentUser(c)})
}

func (h *Handler) logout(c *gin.Context) {
	c.JSON(http.StatusOK, gin.H{"ok": true})
}
