// Package casdoor provisions matching game accounts in Casdoor. The game keeps
// its own password database during the transition, so Casdoor receives the
// already-hashed password together with an explicit, deterministic user ID.
package casdoor

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/cookiejar"
	"net/url"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	// SubjectPrefix is prepended to the game user ID to form a deterministic
	// Casdoor user ID / OIDC subject. This keeps mapping creation and login in
	// sync without relying on Casdoor's generated IDs.
	SubjectPrefix = "wenmo-"

	requestTimeout = 20 * time.Second
)

// Subject returns the Casdoor user ID / OIDC subject for a game user.
func Subject(gameUserID int64) string {
	return SubjectPrefix + strconv.FormatInt(gameUserID, 10)
}

// Config describes the game-to-Casdoor provisioning connection.
type Config struct {
	APIURL   string
	Org      string
	App      string
	Username string
	Password string
}

// Client is a small Casdoor admin API client. It authenticates as the
// dedicated organization-admin sync account, not the global admin.
type Client struct {
	cfg  Config
	http *http.Client

	mu       sync.Mutex
	loggedIn bool
}

// New builds a client with an isolated cookie jar.
func New(cfg Config) *Client {
	cfg.APIURL = strings.TrimRight(strings.TrimSpace(cfg.APIURL), "/")
	cfg.Org = strings.TrimSpace(cfg.Org)
	cfg.App = strings.TrimSpace(cfg.App)
	cfg.Username = strings.TrimSpace(cfg.Username)
	jar, _ := cookiejar.New(nil)
	return &Client{
		cfg: cfg,
		http: &http.Client{
			Jar:     jar,
			Timeout: requestTimeout,
		},
	}
}

// Enabled is true only when all provisioning settings are present.
func (c *Client) Enabled() bool {
	return c != nil && c.cfg.APIURL != "" && c.cfg.Org != "" &&
		c.cfg.App != "" && c.cfg.Username != "" && c.cfg.Password != ""
}

func (c *Client) enabled() bool { return c.Enabled() }

// User describes the Casdoor account to create or update.
type User struct {
	ID            string
	Owner         string
	Name          string
	DisplayName   string
	Email         string
	EmailVerified bool
	PasswordHash  string
}

type apiResponse struct {
	Status string          `json:"status"`
	Msg    string          `json:"msg"`
	Data   json.RawMessage `json:"data"`
}

type userResponse struct {
	ID            string `json:"id"`
	Owner         string `json:"owner"`
	Name          string `json:"name"`
	DisplayName   string `json:"displayName"`
	Email         string `json:"email"`
	EmailVerified bool   `json:"emailVerified"`
	PasswordType  string `json:"passwordType"`
}

// EnsureUser creates the Casdoor account, or updates its password if the
// deterministic account already exists. A name collision with a different
// Casdoor user ID is reported instead of silently taking over that account.
func (c *Client) EnsureUser(ctx context.Context, user User) error {
	if !c.enabled() {
		return errors.New("Casdoor 同步未配置")
	}
	if user.ID == "" || user.Name == "" || user.PasswordHash == "" {
		return errors.New("Casdoor 同步用户参数不完整")
	}
	owner := user.Owner
	if owner == "" {
		owner = c.cfg.Org
	}

	existing, err := c.getUser(ctx, owner, user.Name)
	if err != nil {
		return err
	}
	if existing != nil {
		if existing.ID != "" && existing.ID != user.ID {
			return fmt.Errorf("Casdoor 用户名 %s 已被其他用户 ID 占用", user.Name)
		}
		return c.updatePassword(ctx, user)
	}
	return c.addUser(ctx, user)
}

func (c *Client) addUser(ctx context.Context, user User) error {
	owner := user.Owner
	if owner == "" {
		owner = c.cfg.Org
	}
	payload := map[string]any{
		"owner":             owner,
		"id":                user.ID,
		"name":              user.Name,
		"displayName":       user.DisplayName,
		"password":          user.PasswordHash,
		"passwordType":      "bcrypt",
		"email":             user.Email,
		"emailVerified":     user.EmailVerified,
		"type":              "normal-user",
		"signupApplication": c.cfg.App,
		"registerType":      "Add User",
	}
	var resp apiResponse
	if err := c.call(ctx, http.MethodPost, "/api/add-user", nil, payload, &resp); err != nil {
		return err
	}
	if resp.Status != "ok" {
		return fmt.Errorf("Casdoor 创建用户失败: %s", resp.Msg)
	}
	return nil
}

func (c *Client) updatePassword(ctx context.Context, user User) error {
	owner := user.Owner
	if owner == "" {
		owner = c.cfg.Org
	}
	query := url.Values{
		"id":      {owner + "/" + user.Name},
		"columns": {"password,password_type"},
	}
	payload := map[string]any{
		"owner":        owner,
		"name":         user.Name,
		"password":     user.PasswordHash,
		"passwordType": "bcrypt",
	}
	var resp apiResponse
	if err := c.call(ctx, http.MethodPost, "/api/update-user", query, payload, &resp); err != nil {
		return err
	}
	if resp.Status != "ok" {
		return fmt.Errorf("Casdoor 更新密码失败: %s", resp.Msg)
	}
	return nil
}

func (c *Client) getUser(ctx context.Context, owner, name string) (*userResponse, error) {
	query := url.Values{"id": {owner + "/" + name}}
	var resp apiResponse
	if err := c.call(ctx, http.MethodGet, "/api/get-user", query, nil, &resp); err != nil {
		return nil, err
	}
	if resp.Status != "ok" {
		return nil, fmt.Errorf("Casdoor 查询用户失败: %s", resp.Msg)
	}
	if len(resp.Data) == 0 || string(resp.Data) == "null" {
		return nil, nil
	}
	var user userResponse
	if err := json.Unmarshal(resp.Data, &user); err != nil {
		return nil, fmt.Errorf("解析 Casdoor 用户失败: %w", err)
	}
	if user.ID == "" && user.Name == "" {
		return nil, nil
	}
	return &user, nil
}

func (c *Client) login(ctx context.Context) (bool, error) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.loggedIn {
		return false, nil
	}
	payload := map[string]any{
		"type":         "login",
		"application":  c.cfg.App,
		"organization": c.cfg.Org,
		"username":     c.cfg.Username,
		"password":     c.cfg.Password,
	}
	resp, err := c.do(ctx, http.MethodPost, "/api/login", nil, payload)
	if err != nil {
		return false, err
	}
	var parsed apiResponse
	if err := json.Unmarshal(resp, &parsed); err != nil {
		return false, fmt.Errorf("解析 Casdoor 登录响应失败: %w", err)
	}
	if parsed.Status != "ok" {
		return false, fmt.Errorf("Casdoor 同步账号登录失败: %s", parsed.Msg)
	}
	c.loggedIn = true
	return true, nil
}

func (c *Client) call(ctx context.Context, method, path string, query url.Values, payload, out any) error {
	if !c.enabled() {
		return errors.New("Casdoor 同步未配置")
	}
	if _, err := c.login(ctx); err != nil {
		return err
	}
	data, err := c.do(ctx, method, path, query, payload)
	if err != nil {
		return err
	}
	var parsed apiResponse
	if err := json.Unmarshal(data, &parsed); err != nil {
		return fmt.Errorf("解析 Casdoor 响应失败: %w", err)
	}
	// A session can expire while the worker is running. Drop it and retry once.
	if parsed.Status != "ok" && isUnauthorized(parsed.Msg) {
		c.mu.Lock()
		c.loggedIn = false
		c.mu.Unlock()
		if _, err := c.login(ctx); err != nil {
			return err
		}
		data, err = c.do(ctx, method, path, query, payload)
		if err != nil {
			return err
		}
		if err := json.Unmarshal(data, &parsed); err != nil {
			return fmt.Errorf("解析 Casdoor 响应失败: %w", err)
		}
	}
	if out != nil {
		switch target := out.(type) {
		case *apiResponse:
			*target = parsed
		default:
			if len(parsed.Data) > 0 && string(parsed.Data) != "null" {
				if err := json.Unmarshal(parsed.Data, target); err != nil {
					return err
				}
			}
		}
	}
	return nil
}

func (c *Client) do(ctx context.Context, method, path string, query url.Values, payload any) ([]byte, error) {
	u := c.cfg.APIURL + path
	if len(query) > 0 {
		u += "?" + query.Encode()
	}
	var body io.Reader
	if payload != nil {
		raw, err := json.Marshal(payload)
		if err != nil {
			return nil, err
		}
		body = bytes.NewReader(raw)
	}
	req, err := http.NewRequestWithContext(ctx, method, u, body)
	if err != nil {
		return nil, err
	}
	if payload != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, err := c.http.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return nil, err
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("Casdoor HTTP %d: %s", resp.StatusCode, strings.TrimSpace(string(data)))
	}
	return data, nil
}

func isUnauthorized(message string) bool {
	message = strings.ToLower(message)
	return strings.Contains(message, "please sign in") ||
		strings.Contains(message, "unauthorized") ||
		strings.Contains(message, "not logged in") ||
		strings.Contains(message, "session")
}
