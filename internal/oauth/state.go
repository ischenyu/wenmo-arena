// Package oauth implements the outbound OpenID Connect login flow. The
// identity provider is trusted only after its discovery document, ID token and
// short-lived state cookie all pass validation.
package oauth

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/url"
	"strings"
	"time"
)

// StateCookieName is the browser binding for an in-flight OAuth login.
const StateCookieName = "wenmo_oauth_state"

var (
	// ErrInvalidState means the OAuth state cookie was missing, tampered with
	// or expired. The callback must not exchange a code in that case.
	ErrInvalidState = errors.New("OAuth 登录状态无效或已过期")
)

// State carries the PKCE verifier, OIDC nonce and post-login destination in a
// signed, HttpOnly cookie. Keeping these values out of the URL avoids leaking
// the verifier through browser history or referrers.
type State struct {
	State     string `json:"s"`
	Verifier  string `json:"v"`
	Nonce     string `json:"n"`
	Redirect  string `json:"r"`
	ExpiresAt int64  `json:"e"`
}

// NewState creates a fresh OAuth state, PKCE verifier and OIDC nonce.
func NewState(redirect string, ttl time.Duration) (State, error) {
	state, err := randomToken()
	if err != nil {
		return State{}, err
	}
	verifier, err := randomToken()
	if err != nil {
		return State{}, err
	}
	nonce, err := randomToken()
	if err != nil {
		return State{}, err
	}
	return State{
		State:     state,
		Verifier:  verifier,
		Nonce:     nonce,
		Redirect:  SafeRedirect(redirect),
		ExpiresAt: time.Now().Add(ttl).Unix(),
	}, nil
}

// Encode signs the state for storage in an HttpOnly cookie.
func (s State) Encode(secret string) (string, error) {
	body, err := json.Marshal(s)
	if err != nil {
		return "", err
	}
	payload := base64.RawURLEncoding.EncodeToString(body)
	mac := hmac.New(sha256.New, stateKey(secret))
	_, _ = mac.Write([]byte(payload))
	signature := base64.RawURLEncoding.EncodeToString(mac.Sum(nil))
	return payload + "." + signature, nil
}

// DecodeState verifies the cookie signature and expiry before returning it.
func DecodeState(secret, raw string) (State, error) {
	parts := strings.Split(raw, ".")
	if len(parts) != 2 {
		return State{}, ErrInvalidState
	}
	mac := hmac.New(sha256.New, stateKey(secret))
	_, _ = mac.Write([]byte(parts[0]))
	expected := mac.Sum(nil)
	provided, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil || subtle.ConstantTimeCompare(expected, provided) != 1 {
		return State{}, ErrInvalidState
	}
	body, err := base64.RawURLEncoding.DecodeString(parts[0])
	if err != nil {
		return State{}, ErrInvalidState
	}
	var state State
	if err := json.Unmarshal(body, &state); err != nil {
		return State{}, ErrInvalidState
	}
	if state.State == "" || state.Verifier == "" || state.Nonce == "" ||
		state.ExpiresAt <= time.Now().Unix() {
		return State{}, ErrInvalidState
	}
	state.Redirect = SafeRedirect(state.Redirect)
	return state, nil
}

// SafeRedirect only accepts same-origin absolute paths. OAuth start accepts a
// user-controlled redirect, so protocol-relative and absolute URLs are dropped.
func SafeRedirect(raw string) string {
	raw = strings.TrimSpace(raw)
	if raw == "" || len(raw) > 512 || !strings.HasPrefix(raw, "/") ||
		strings.HasPrefix(raw, "//") || strings.ContainsAny(raw, "\\\r\n") {
		return "/"
	}
	u, err := url.Parse(raw)
	if err != nil || u.IsAbs() || u.Host != "" {
		return "/"
	}
	if u.Path == "/login" || u.Path == "/oauth/callback" {
		return "/"
	}
	return raw
}

func stateKey(secret string) []byte {
	sum := sha256.Sum256([]byte("wenmo-oauth-state:" + secret))
	return sum[:]
}

func randomToken() (string, error) {
	buf := make([]byte, 32)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return base64.RawURLEncoding.EncodeToString(buf), nil
}
