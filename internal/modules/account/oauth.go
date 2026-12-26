package account

import (
	"crypto/subtle"
	"errors"
	"log"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/oauth"
	"wenmo-arena/internal/store"
)

const oauthCodeTTL = 2 * time.Minute

type oauthCode struct {
	UserID   int64
	Issuer   string
	Subject  string
	Email    string
	Redirect string
	Expires  time.Time
}

func (h *Handler) oauthStart(c *gin.Context) {
	if !h.oidc.Enabled() {
		redirectOAuthError(c, "unavailable")
		return
	}
	state, err := oauth.NewState(c.Query("redirect"), 10*time.Minute)
	if err != nil {
		log.Printf("oauth state generation failed: %v", err)
		redirectOAuthError(c, "unavailable")
		return
	}
	authURL, err := h.oidc.AuthURL(c.Request.Context(), state.State, state.Verifier, state.Nonce)
	if err != nil {
		log.Printf("oauth discovery failed: %v", err)
		redirectOAuthError(c, "unavailable")
		return
	}
	signed, err := state.Encode(h.deps.Config.JWTSecret)
	if err != nil {
		log.Printf("oauth state signing failed: %v", err)
		redirectOAuthError(c, "unavailable")
		return
	}
	http.SetCookie(c.Writer, &http.Cookie{
		Name:     oauth.StateCookieName,
		Value:    signed,
		Path:     "/api/auth/oauth",
		MaxAge:   int((10 * time.Minute).Seconds()),
		Expires:  time.Now().Add(10 * time.Minute),
		HttpOnly: true,
		Secure:   oauthCookieSecure(h.deps),
		SameSite: http.SameSiteLaxMode,
	})
	c.Header("Cache-Control", "no-store")
	c.Redirect(http.StatusFound, authURL)
}

func (h *Handler) oauthCallback(c *gin.Context) {
	rawCookie, cookieErr := c.Cookie(oauth.StateCookieName)
	clearOAuthCookie(c, h.deps)
	if !h.oidc.Enabled() {
		redirectOAuthError(c, "unavailable")
		return
	}
	if cookieErr != nil {
		redirectOAuthError(c, "state")
		return
	}
	state, err := oauth.DecodeState(h.deps.Config.JWTSecret, rawCookie)
	if err != nil {
		redirectOAuthError(c, "state")
		return
	}
	if c.Query("error") != "" {
		redirectOAuthError(c, "denied")
		return
	}
	if subtle.ConstantTimeCompare([]byte(c.Query("state")), []byte(state.State)) != 1 {
		redirectOAuthError(c, "state")
		return
	}
	code := strings.TrimSpace(c.Query("code"))
	if code == "" {
		redirectOAuthError(c, "exchange")
		return
	}
	claims, err := h.oidc.Exchange(c.Request.Context(), code, state.Verifier, state.Nonce)
	if err != nil {
		log.Printf("oauth code exchange failed: %v", err)
		redirectOAuthError(c, "exchange")
		return
	}

	email := ""
	emailVerified := false
	if valid, ok := validEmail(claims.Email); ok {
		email = valid
		emailVerified = claims.EmailVerified
	}
	usernameSource := claims.PreferredUsername
	if usernameSource == "" {
		usernameSource = claims.Name
	}
	username := oauth.Username(usernameSource, claims.Issuer, claims.Subject)
	nickname := oauth.Nickname(claims.DisplayName, claims.Nickname, claims.Name,
		claims.PreferredUsername, emailLocalPart(email))
	passwordHash := ""
	if h.deps.Config.OAuthAutoRegister {
		passwordHash, err = auth.HashPassword(auth.RandomToken(32))
		if err != nil {
			log.Printf("oauth password generation failed: %v", err)
			redirectOAuthError(c, "exchange")
			return
		}
	}

	result, err := h.deps.Store.ResolveOAuthLogin(c.Request.Context(), store.OAuthLoginParams{
		Issuer:        claims.Issuer,
		Subject:       claims.Subject,
		Email:         email,
		EmailVerified: emailVerified,
		AutoRegister:  h.deps.Config.OAuthAutoRegister,
		Username:      username,
		Nickname:      nickname,
		PasswordHash:  passwordHash,
	})
	if err != nil {
		if errors.Is(err, store.ErrOAuthUnlinked) {
			redirectOAuthError(c, "not_linked")
			return
		}
		log.Printf("oauth account resolve failed: %v", err)
		redirectOAuthError(c, "exchange")
		return
	}
	if result.User.Status != "active" {
		redirectOAuthError(c, "disabled")
		return
	}

	loginCode, err := h.issueOAuthCode(oauthCode{
		UserID:   result.User.ID,
		Issuer:   claims.Issuer,
		Subject:  claims.Subject,
		Email:    email,
		Redirect: state.Redirect,
		Expires:  time.Now().Add(oauthCodeTTL),
	})
	if err != nil {
		log.Printf("oauth login code failed: %v", err)
		redirectOAuthError(c, "exchange")
		return
	}
	log.Printf("oauth login user=%d created=%t linked=%t", result.User.ID, result.Created, result.Linked)
	c.Header("Cache-Control", "no-store")
	c.Redirect(http.StatusFound, "/oauth/callback?code="+url.QueryEscape(loginCode))
}

func (h *Handler) oauthExchange(c *gin.Context) {
	var req struct {
		Code string `json:"code"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "登录凭证格式不正确")
		return
	}
	req.Code = strings.TrimSpace(req.Code)
	if req.Code == "" {
		httpx.Abort(c, http.StatusBadRequest, "缺少登录凭证")
		return
	}
	entry, ok := h.takeOAuthCode(req.Code)
	if !ok || time.Now().After(entry.Expires) {
		httpx.Abort(c, http.StatusBadRequest, "登录凭证已失效，请重新发起 OAuth 登录")
		return
	}
	u, err := h.deps.Store.GetUserByID(c.Request.Context(), entry.UserID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if u.Status != "active" {
		msg := "账号已被停用"
		if u.BanReason != "" {
			msg += "：" + u.BanReason
		}
		httpx.Abort(c, http.StatusForbidden, msg)
		return
	}
	ip := h.deps.ResolveUserIP(c, &u)
	u.LastIP = ip
	_ = h.deps.Store.TouchLogin(c.Request.Context(), u.ID, ip)
	_ = h.deps.Store.TouchOAuthIdentity(c.Request.Context(), entry.Issuer, entry.Subject, entry.Email)
	h.deps.Activity(c, &u, models.ActivityEvent{
		EventType: "login",
		Detail:    map[string]any{"method": "oauth"},
	})
	token, exp, err := h.deps.Auth.IssueAccessToken(u.ID, u.Username, u.Role)
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "签发登录凭证失败")
		return
	}
	c.JSON(http.StatusOK, gin.H{
		"token": token, "expiresAt": exp, "user": u, "redirect": entry.Redirect,
	})
}

func (h *Handler) issueOAuthCode(entry oauthCode) (string, error) {
	code := auth.RandomToken(24)
	h.oauthMu.Lock()
	defer h.oauthMu.Unlock()
	now := time.Now()
	for key, value := range h.oauthCodes {
		if now.After(value.Expires) {
			delete(h.oauthCodes, key)
		}
	}
	h.oauthCodes[code] = entry
	return code, nil
}

func (h *Handler) takeOAuthCode(code string) (oauthCode, bool) {
	h.oauthMu.Lock()
	defer h.oauthMu.Unlock()
	entry, ok := h.oauthCodes[code]
	if ok {
		delete(h.oauthCodes, code)
	}
	return entry, ok
}

func redirectOAuthError(c *gin.Context, code string) {
	c.Header("Cache-Control", "no-store")
	c.Redirect(http.StatusFound, "/login?oauth_error="+url.QueryEscape(code))
}

func clearOAuthCookie(c *gin.Context, deps *httpx.Deps) {
	http.SetCookie(c.Writer, &http.Cookie{
		Name:     oauth.StateCookieName,
		Value:    "",
		Path:     "/api/auth/oauth",
		MaxAge:   -1,
		Expires:  time.Unix(0, 0),
		HttpOnly: true,
		Secure:   oauthCookieSecure(deps),
		SameSite: http.SameSiteLaxMode,
	})
}

func oauthCookieSecure(deps *httpx.Deps) bool {
	return deps != nil && strings.HasPrefix(strings.ToLower(deps.Config.AppBaseURL), "https://")
}

func emailLocalPart(email string) string {
	if at := strings.IndexByte(email, '@'); at > 0 {
		return email[:at]
	}
	return email
}
