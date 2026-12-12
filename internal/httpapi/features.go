package httpapi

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
	"strconv"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"

	"wenmo-arena/internal/auth"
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

func (a *API) bindEmail(c *gin.Context) {
	u := currentUser(c)
	if u.IsGuest {
		abort(c, http.StatusForbidden, "请先登录或注册账号后再绑定邮箱")
		return
	}
	var req struct {
		Email    string `json:"email"`
		Password string `json:"password"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	email, ok := validEmail(req.Email)
	if !ok {
		abort(c, http.StatusBadRequest, "请输入正确的邮箱地址")
		return
	}
	if req.Password == "" {
		abort(c, http.StatusBadRequest, "请输入当前密码")
		return
	}
	stored, err := a.store.GetUserByID(c.Request.Context(), u.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	secret, err := a.store.GetUserByUsername(c.Request.Context(), stored.Username)
	if err != nil || !auth.CheckPassword(secret.PasswordHash, req.Password) {
		abort(c, http.StatusUnauthorized, "当前密码不正确")
		return
	}
	updated, err := a.store.SetEmail(c.Request.Context(), u.ID, email)
	if err == store.ErrConflict {
		abort(c, http.StatusConflict, "该邮箱已被其他账号绑定")
		return
	}
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if !a.mail.Configured() {
		abort(c, http.StatusServiceUnavailable, "邮件服务未配置，暂时无法发送验证码")
		return
	}
	code, err := makeCode()
	if err != nil {
		abort(c, http.StatusInternalServerError, "验证码生成失败")
		return
	}
	token := auth.RandomToken(24)
	codeSum := sha256.Sum256([]byte(code))
	tokenSum := sha256.Sum256([]byte(token))
	if err := a.store.CreateEmailVerification(c.Request.Context(), uuid.NewString(), u.ID, email,
		hex.EncodeToString(codeSum[:]), hex.EncodeToString(tokenSum[:]), time.Now().Add(30*time.Minute)); err != nil {
		writeStoreError(c, err)
		return
	}
	link := a.mail.VerifyLink(token)
	if err := a.mail.SendEmailVerify(email, code, link); err != nil {
		log.Printf("email verify mail to %s not sent: %v", email, err)
		abort(c, http.StatusBadGateway, "验证邮件发送失败，请稍后重试")
		return
	}
	a.rememberUserIP(c, &updated)
	c.JSON(http.StatusOK, gin.H{"user": updated, "verificationSent": true})
}

func makeCode() (string, error) {
	n, err := rand.Int(rand.Reader, big.NewInt(1000000))
	if err != nil {
		return "", err
	}
	return fmt.Sprintf("%06d", n.Int64()), nil
}

func (a *API) resendEmailVerification(c *gin.Context) {
	u := currentUser(c)
	if u.IsGuest {
		abort(c, http.StatusForbidden, "请先登录")
		return
	}
	if u.Email == "" {
		abort(c, http.StatusBadRequest, "请先绑定邮箱")
		return
	}
	if !a.mail.Configured() {
		abort(c, http.StatusServiceUnavailable, "邮件服务未配置")
		return
	}
	code, err := makeCode()
	if err != nil {
		abort(c, http.StatusInternalServerError, "验证码生成失败")
		return
	}
	token := auth.RandomToken(24)
	codeSum := sha256.Sum256([]byte(code))
	tokenSum := sha256.Sum256([]byte(token))
	if err := a.store.CreateEmailVerification(c.Request.Context(), uuid.NewString(), u.ID, u.Email,
		hex.EncodeToString(codeSum[:]), hex.EncodeToString(tokenSum[:]), time.Now().Add(30*time.Minute)); err != nil {
		writeStoreError(c, err)
		return
	}
	if err := a.mail.SendEmailVerify(u.Email, code, a.mail.VerifyLink(token)); err != nil {
		log.Printf("email verify mail to %s not sent: %v", u.Email, err)
		abort(c, http.StatusBadGateway, "验证邮件发送失败，请稍后重试")
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true, "verificationSent": true})
}

func (a *API) verifyEmail(c *gin.Context) {
	var req struct {
		Token string `json:"token"`
		Email string `json:"email"`
		Code  string `json:"code"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if req.Token != "" {
		sum := sha256.Sum256([]byte(req.Token))
		if _, err := a.store.VerifyEmailToken(c.Request.Context(), hex.EncodeToString(sum[:])); err != nil {
			abort(c, http.StatusBadRequest, "验证链接已失效或已使用")
			return
		}
		c.JSON(http.StatusOK, gin.H{"ok": true, "verified": true})
		return
	}
	email, ok := validEmail(req.Email)
	if !ok || len(strings.TrimSpace(req.Code)) != 6 {
		abort(c, http.StatusBadRequest, "请输入邮箱和 6 位验证码")
		return
	}
	sum := sha256.Sum256([]byte(strings.TrimSpace(req.Code)))
	verified, err := a.store.VerifyEmailCode(c.Request.Context(), email, hex.EncodeToString(sum[:]))
	if err != nil {
		abort(c, http.StatusBadRequest, "验证码已失效，请重新发送")
		return
	}
	if !verified {
		abort(c, http.StatusBadRequest, "验证码不正确或尝试次数过多")
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true, "verified": true})
}

func (a *API) forgotPassword(c *gin.Context) {
	var req struct {
		Email string `json:"email"`
	}
	_ = c.ShouldBindJSON(&req)
	// 无论邮箱是否存在都返回同一提示，避免枚举账号。
	c.JSON(http.StatusOK, gin.H{"ok": true, "message": "如果该邮箱已绑定账号，重置链接会发送到邮箱"})
	email, ok := validEmail(req.Email)
	if !ok {
		return
	}
	userID, err := a.store.GetUserIDByEmail(c.Request.Context(), email)
	if err != nil {
		return
	}
	token := auth.RandomToken(24)
	sum := sha256.Sum256([]byte(token))
	resetID := uuid.NewString()
	if err := a.store.CreatePasswordReset(c.Request.Context(), resetID, userID, hex.EncodeToString(sum[:]), time.Now().Add(30*time.Minute)); err != nil {
		log.Printf("create password reset: %v", err)
		return
	}
	link := a.mail.ResetLink(token)
	if !a.mail.Configured() {
		log.Printf("SMTP 未配置，%s 的密码重置链接：%s", email, link)
	} else if err := a.mail.SendPasswordReset(email, link); err != nil {
		log.Printf("password reset mail to %s not sent: %v", email, err)
	}
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = a.store.CleanupPasswordResets(ctx)
	}()
}

func (a *API) resetPassword(c *gin.Context) {
	var req struct {
		Token    string `json:"token"`
		Password string `json:"password"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if len(req.Token) < 20 {
		abort(c, http.StatusBadRequest, "重置链接无效")
		return
	}
	if err := auth.ValidatePassword(req.Password); err != nil {
		abort(c, http.StatusBadRequest, err.Error())
		return
	}
	hash, err := auth.HashPassword(req.Password)
	if err != nil {
		abort(c, http.StatusInternalServerError, "密码处理失败")
		return
	}
	sum := sha256.Sum256([]byte(req.Token))
	if err := a.store.ResetPassword(c.Request.Context(), hex.EncodeToString(sum[:]), hash); err != nil {
		abort(c, http.StatusBadRequest, "重置链接已失效或已使用")
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}

func (a *API) publicAnnouncements(c *gin.Context) {
	items, err := a.store.Announcements(c.Request.Context(), true, 10)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (a *API) adminAnnouncements(c *gin.Context) {
	items, err := a.store.Announcements(c.Request.Context(), false, 50)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

type announcementRequest struct {
	Title   string `json:"title"`
	Content string `json:"content"`
	Active  *bool  `json:"active"`
	Pinned  *bool  `json:"pinned"`
}

func (r announcementRequest) valid(c *gin.Context) (string, string, bool) {
	title := strings.TrimSpace(r.Title)
	content := strings.TrimSpace(r.Content)
	if len([]rune(title)) < 2 || len([]rune(title)) > 80 {
		abort(c, http.StatusBadRequest, "公告标题需为 2-80 个字符")
		return "", "", false
	}
	if len([]rune(content)) < 2 || len([]rune(content)) > 2000 {
		abort(c, http.StatusBadRequest, "公告内容需为 2-2000 个字符")
		return "", "", false
	}
	return title, content, true
}

func (a *API) createAnnouncement(c *gin.Context) {
	var req announcementRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	title, content, ok := req.valid(c)
	if !ok {
		return
	}
	active, pinned := true, false
	if req.Active != nil {
		active = *req.Active
	}
	if req.Pinned != nil {
		pinned = *req.Pinned
	}
	u := currentUser(c)
	item, err := a.store.CreateAnnouncement(c.Request.Context(), title, content, active, pinned, u.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, gin.H{"announcement": item})
}

func (a *API) updateAnnouncement(c *gin.Context) {
	id, err := strconv.ParseInt(c.Param("id"), 10, 64)
	if err != nil {
		abort(c, http.StatusBadRequest, "公告 ID 不正确")
		return
	}
	var req announcementRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	title, content, ok := req.valid(c)
	if !ok {
		return
	}
	active, pinned := true, false
	if req.Active != nil {
		active = *req.Active
	}
	if req.Pinned != nil {
		pinned = *req.Pinned
	}
	item, err := a.store.UpdateAnnouncement(c.Request.Context(), id, title, content, active, pinned)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"announcement": item})
}

func (a *API) deleteAnnouncement(c *gin.Context) {
	id, err := strconv.ParseInt(c.Param("id"), 10, 64)
	if err != nil {
		abort(c, http.StatusBadRequest, "公告 ID 不正确")
		return
	}
	if err := a.store.DeleteAnnouncement(c.Request.Context(), id); err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}

func (a *API) securityEvents(c *gin.Context) {
	items, err := a.store.SecurityEvents(c.Request.Context(), 50)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}
