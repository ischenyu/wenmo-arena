package account

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"log"
	"math/big"
	"net/http"
	"net/mail"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/casdoor"
	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/store"
)

func validEmail(raw string) (string, bool) {
	raw = strings.ToLower(strings.TrimSpace(raw))
	if raw == "" || len(raw) > 254 {
		return "", false
	}
	addr, err := mail.ParseAddress(raw)
	if err != nil || strings.ToLower(addr.Address) != raw {
		return "", false
	}
	return raw, true
}

func (h *Handler) bindEmail(c *gin.Context) {
	u := httpx.CurrentUser(c)
	if u.IsGuest {
		httpx.Abort(c, http.StatusForbidden, "请先登录或注册账号后再绑定邮箱")
		return
	}
	var req struct {
		Email    string `json:"email"`
		Password string `json:"password"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	email, ok := validEmail(req.Email)
	if !ok {
		httpx.Abort(c, http.StatusBadRequest, "请输入正确的邮箱地址")
		return
	}
	if req.Password == "" {
		httpx.Abort(c, http.StatusBadRequest, "请输入当前密码")
		return
	}
	stored, err := h.deps.Store.GetUserByID(c.Request.Context(), u.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	secret, err := h.deps.Store.GetUserByUsername(c.Request.Context(), stored.Username)
	if err != nil || !auth.CheckPassword(secret.PasswordHash, req.Password) {
		httpx.Abort(c, http.StatusUnauthorized, "当前密码不正确")
		return
	}
	updated, err := h.deps.Store.SetEmail(c.Request.Context(), u.ID, email)
	if err == store.ErrConflict {
		httpx.Abort(c, http.StatusConflict, "该邮箱已被其他账号绑定")
		return
	}
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if !h.deps.Mail.Configured() {
		httpx.Abort(c, http.StatusServiceUnavailable, "邮件服务未配置，暂时无法发送验证码")
		return
	}
	code, err := makeCode()
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "验证码生成失败")
		return
	}
	token := auth.RandomToken(24)
	codeSum := sha256.Sum256([]byte(code))
	tokenSum := sha256.Sum256([]byte(token))
	if err := h.deps.Store.CreateEmailVerification(c.Request.Context(), uuid.NewString(), u.ID, email,
		hex.EncodeToString(codeSum[:]), hex.EncodeToString(tokenSum[:]), time.Now().Add(30*time.Minute)); err != nil {
		httpx.StoreError(c, err)
		return
	}
	link := h.deps.Mail.VerifyLink(token)
	if err := h.deps.Mail.SendEmailVerify(email, code, link); err != nil {
		log.Printf("email verify mail to %s not sent: %v", email, err)
		httpx.Abort(c, http.StatusBadGateway, "验证邮件发送失败，请稍后重试")
		return
	}
	h.deps.RememberUserIP(c, &updated)
	c.JSON(http.StatusOK, gin.H{"user": updated, "verificationSent": true})
}

func makeCode() (string, error) {
	n, err := rand.Int(rand.Reader, big.NewInt(1000000))
	if err != nil {
		return "", err
	}
	return fmt.Sprintf("%06d", n.Int64()), nil
}

func (h *Handler) resendEmailVerification(c *gin.Context) {
	u := httpx.CurrentUser(c)
	if u.IsGuest {
		httpx.Abort(c, http.StatusForbidden, "请先登录")
		return
	}
	if u.Email == "" {
		httpx.Abort(c, http.StatusBadRequest, "请先绑定邮箱")
		return
	}
	if !h.deps.Mail.Configured() {
		httpx.Abort(c, http.StatusServiceUnavailable, "邮件服务未配置")
		return
	}
	code, err := makeCode()
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "验证码生成失败")
		return
	}
	token := auth.RandomToken(24)
	codeSum := sha256.Sum256([]byte(code))
	tokenSum := sha256.Sum256([]byte(token))
	if err := h.deps.Store.CreateEmailVerification(c.Request.Context(), uuid.NewString(), u.ID, u.Email,
		hex.EncodeToString(codeSum[:]), hex.EncodeToString(tokenSum[:]), time.Now().Add(30*time.Minute)); err != nil {
		httpx.StoreError(c, err)
		return
	}
	if err := h.deps.Mail.SendEmailVerify(u.Email, code, h.deps.Mail.VerifyLink(token)); err != nil {
		log.Printf("email verify mail to %s not sent: %v", u.Email, err)
		httpx.Abort(c, http.StatusBadGateway, "验证邮件发送失败，请稍后重试")
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true, "verificationSent": true})
}

func (h *Handler) verifyEmail(c *gin.Context) {
	var req struct {
		Token string `json:"token"`
		Email string `json:"email"`
		Code  string `json:"code"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if req.Token != "" {
		sum := sha256.Sum256([]byte(req.Token))
		if _, err := h.deps.Store.VerifyEmailToken(c.Request.Context(), hex.EncodeToString(sum[:])); err != nil {
			httpx.Abort(c, http.StatusBadRequest, "验证链接已失效或已使用")
			return
		}
		c.JSON(http.StatusOK, gin.H{"ok": true, "verified": true})
		return
	}
	email, ok := validEmail(req.Email)
	if !ok || len(strings.TrimSpace(req.Code)) != 6 {
		httpx.Abort(c, http.StatusBadRequest, "请输入邮箱和 6 位验证码")
		return
	}
	sum := sha256.Sum256([]byte(strings.TrimSpace(req.Code)))
	verified, err := h.deps.Store.VerifyEmailCode(c.Request.Context(), email, hex.EncodeToString(sum[:]))
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "验证码已失效，请重新发送")
		return
	}
	if !verified {
		httpx.Abort(c, http.StatusBadRequest, "验证码不正确或尝试次数过多")
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true, "verified": true})
}

func (h *Handler) forgotPassword(c *gin.Context) {
	var req struct {
		Email string `json:"email"`
	}
	_ = c.ShouldBindJSON(&req)
	// Always return the same message to avoid account enumeration.
	c.JSON(http.StatusOK, gin.H{"ok": true, "message": "如果该邮箱已绑定账号，重置链接会发送到邮箱"})
	email, ok := validEmail(req.Email)
	if !ok {
		return
	}
	userID, err := h.deps.Store.GetUserIDByEmail(c.Request.Context(), email)
	if err != nil {
		return
	}
	token := auth.RandomToken(24)
	sum := sha256.Sum256([]byte(token))
	if err := h.deps.Store.CreatePasswordReset(c.Request.Context(), uuid.NewString(), userID,
		hex.EncodeToString(sum[:]), time.Now().Add(30*time.Minute)); err != nil {
		log.Printf("create password reset: %v", err)
		return
	}
	link := h.deps.Mail.ResetLink(token)
	if !h.deps.Mail.Configured() {
		log.Printf("SMTP 未配置，%s 的密码重置链接：%s", email, link)
	} else if err := h.deps.Mail.SendPasswordReset(email, link); err != nil {
		log.Printf("password reset mail to %s not sent: %v", email, err)
	}
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = h.deps.Store.CleanupPasswordResets(ctx)
	}()
}

func (h *Handler) resetPassword(c *gin.Context) {
	var req struct {
		Token    string `json:"token"`
		Password string `json:"password"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if len(req.Token) < 20 {
		httpx.Abort(c, http.StatusBadRequest, "重置链接无效")
		return
	}
	if err := auth.ValidatePassword(req.Password); err != nil {
		httpx.Abort(c, http.StatusBadRequest, err.Error())
		return
	}
	hash, err := auth.HashPassword(req.Password)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "密码处理失败")
		return
	}
	sum := sha256.Sum256([]byte(req.Token))
	userID, err := h.deps.Store.ResetPassword(c.Request.Context(), hex.EncodeToString(sum[:]), hash)
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "重置链接已失效或已使用")
		return
	}
	if h.deps.Config.CasdoorSyncEnabled() {
		if err := h.deps.Store.UpsertOAuthIdentity(c.Request.Context(), userID,
			h.deps.Config.OAuthIssuer, casdoor.Subject(userID), ""); err != nil {
			log.Printf("casdoor sync: link reset user=%d: %v", userID, err)
		}
		if err := h.deps.Store.EnqueueCasdoorSync(c.Request.Context(), userID); err != nil {
			log.Printf("casdoor sync: enqueue reset user=%d: %v", userID, err)
		}
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}
