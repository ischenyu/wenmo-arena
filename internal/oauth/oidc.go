package oauth

import (
	"context"
	"crypto/subtle"
	"errors"
	"fmt"
	"net/http"
	"strings"
	"sync"
	"time"

	"github.com/coreos/go-oidc/v3/oidc"
	"golang.org/x/oauth2"
)

var (
	// ErrNotConfigured indicates the OAuth environment variables are incomplete.
	ErrNotConfigured = errors.New("OAuth 未配置")
	// ErrInvalidToken indicates the provider returned an invalid or mismatched
	// ID token. Details are intentionally logged server-side, not exposed.
	ErrInvalidToken = errors.New("OAuth 身份令牌无效")
)

// Config is the subset of settings needed by the OIDC client.
type Config struct {
	Issuer       string
	ClientID     string
	ClientSecret string
	RedirectURL  string
	Scopes       []string
}

// Claims are the identity fields requested from the provider.
type Claims struct {
	Subject           string `json:"sub"`
	Issuer            string `json:"iss"`
	Name              string `json:"name"`
	DisplayName       string `json:"displayName"`
	Nickname          string `json:"nickname"`
	PreferredUsername string `json:"preferred_username"`
	Email             string `json:"email"`
	EmailVerified     bool   `json:"email_verified"`
}

// Service lazily discovers the provider so the game can start even when the
// identity provider is temporarily restarting.
type Service struct {
	cfg        Config
	httpClient *http.Client

	mu       sync.Mutex
	provider *oidc.Provider
	verifier *oidc.IDTokenVerifier
	oauth    *oauth2.Config
}

// New builds a disabled service when the configuration is incomplete.
func New(cfg Config) *Service {
	cfg.Issuer = strings.TrimRight(strings.TrimSpace(cfg.Issuer), "/")
	cfg.ClientID = strings.TrimSpace(cfg.ClientID)
	cfg.ClientSecret = strings.TrimSpace(cfg.ClientSecret)
	cfg.RedirectURL = strings.TrimSpace(cfg.RedirectURL)
	if len(cfg.Scopes) == 0 {
		cfg.Scopes = []string{"openid", "profile", "email"}
	}
	return &Service{
		cfg:        cfg,
		httpClient: &http.Client{Timeout: 15 * time.Second},
	}
}

// Enabled is true only when every required OIDC setting is present.
func (s *Service) Enabled() bool {
	return s != nil && s.cfg.Issuer != "" && s.cfg.ClientID != "" &&
		s.cfg.ClientSecret != "" && s.cfg.RedirectURL != ""
}

// AuthURL builds the authorization request with PKCE and a nonce.
func (s *Service) AuthURL(ctx context.Context, state, verifier, nonce string) (string, error) {
	_, _, cfg, err := s.ensureProvider(ctx)
	if err != nil {
		return "", err
	}
	return cfg.AuthCodeURL(state,
		oauth2.S256ChallengeOption(verifier),
		oauth2.SetAuthURLParam("nonce", nonce),
	), nil
}

// Exchange redeems the authorization code and returns the verified user
// identity. The token endpoint and ID token issuer are pinned to the configured
// issuer; arbitrary provider URLs are never accepted from request data.
func (s *Service) Exchange(ctx context.Context, code, verifier, nonce string) (Claims, error) {
	_, verifierSvc, cfg, err := s.ensureProvider(ctx)
	if err != nil {
		return Claims{}, err
	}
	tokenCtx := context.WithValue(ctx, oauth2.HTTPClient, s.httpClient)
	token, err := cfg.Exchange(tokenCtx, code, oauth2.VerifierOption(verifier))
	if err != nil {
		return Claims{}, fmt.Errorf("exchange OAuth code: %w", err)
	}
	rawIDToken, ok := token.Extra("id_token").(string)
	if !ok || rawIDToken == "" {
		return Claims{}, fmt.Errorf("%w: provider did not return id_token", ErrInvalidToken)
	}
	idToken, err := verifierSvc.Verify(ctx, rawIDToken)
	if err != nil {
		return Claims{}, fmt.Errorf("%w: %v", ErrInvalidToken, err)
	}
	if subtle.ConstantTimeCompare([]byte(idToken.Nonce), []byte(nonce)) != 1 {
		return Claims{}, fmt.Errorf("%w: nonce mismatch", ErrInvalidToken)
	}
	var claims Claims
	if err := idToken.Claims(&claims); err != nil {
		return Claims{}, fmt.Errorf("%w: decode claims: %v", ErrInvalidToken, err)
	}
	if claims.Subject == "" {
		claims.Subject = idToken.Subject
	}
	if claims.Subject == "" {
		return Claims{}, fmt.Errorf("%w: missing subject", ErrInvalidToken)
	}
	claims.Issuer = idToken.Issuer
	return claims, nil
}

func (s *Service) ensureProvider(ctx context.Context) (*oidc.Provider, *oidc.IDTokenVerifier, *oauth2.Config, error) {
	if !s.Enabled() {
		return nil, nil, nil, ErrNotConfigured
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.provider == nil {
		discoveryCtx := oidc.ClientContext(ctx, s.httpClient)
		provider, err := oidc.NewProvider(discoveryCtx, s.cfg.Issuer)
		if err != nil {
			return nil, nil, nil, fmt.Errorf("发现 OIDC 配置失败: %w", err)
		}
		s.provider = provider
		s.verifier = provider.Verifier(&oidc.Config{ClientID: s.cfg.ClientID})
		s.oauth = &oauth2.Config{
			ClientID:     s.cfg.ClientID,
			ClientSecret: s.cfg.ClientSecret,
			RedirectURL:  s.cfg.RedirectURL,
			Scopes:       s.cfg.Scopes,
			Endpoint:     provider.Endpoint(),
		}
	}
	return s.provider, s.verifier, s.oauth, nil
}
