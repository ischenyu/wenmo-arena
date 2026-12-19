// Package httpx contains the HTTP plumbing shared by every feature module:
// dependency access, authentication middleware, rate limiting and response
// helpers. Feature modules never import each other; they only depend on this
// small package and on the data/auth services.
package httpx

import (
	"context"
	"errors"
	"log"
	"net/http"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/iploc"
	"wenmo-arena/internal/mailer"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/store"
)

const userContextKey = "currentUser"

// Deps is the explicitly shared dependency container passed to every feature
// module. OnlineCount is a function instead of a hub reference so the HTTP
// layer stays independent from the realtime implementation.
type Deps struct {
	Config      *config.Config
	Store       *store.Store
	Auth        *auth.Service
	Mail        *mailer.Mailer
	Geo         *iploc.Service
	OnlineCount func() int
	BuildID     string

	limiter *rateLimiter
	guard   *requestGuard
}

func NewDeps(cfg *config.Config, st *store.Store, authSvc *auth.Service, mail *mailer.Mailer,
	geo *iploc.Service, online func() int) *Deps {
	return &Deps{
		Config: cfg, Store: st, Auth: authSvc, Mail: mail, Geo: geo,
		OnlineCount: online,
		limiter:     newRateLimiter(),
		guard:       newRequestGuard(),
	}
}

// Online returns the current realtime connection count, tolerating modules
// being wired without a hub (API-only tests).
func (d *Deps) Online() int {
	if d == nil || d.OnlineCount == nil {
		return 0
	}
	return d.OnlineCount()
}

func (d *Deps) RequireAuth() gin.HandlerFunc {
	return func(c *gin.Context) {
		raw := TrimBearer(c.GetHeader("Authorization"))
		if raw == "" {
			Abort(c, http.StatusUnauthorized, "请先登录")
			return
		}
		claims, err := d.Auth.ParseAccessToken(raw)
		if err != nil {
			Abort(c, http.StatusUnauthorized, "登录状态已失效，请重新登录")
			return
		}
		u, err := d.Store.GetUserByID(c.Request.Context(), claims.UserID)
		if err != nil {
			Abort(c, http.StatusUnauthorized, "账号不存在")
			return
		}
		if u.Status != "active" {
			msg := "账号已被停用"
			if u.BanReason != "" {
				msg += "：" + u.BanReason
			}
			Abort(c, http.StatusForbidden, msg)
			return
		}
		d.RememberUserIP(c, &u)
		c.Set(userContextKey, u)
		c.Next()
	}
}

func (d *Deps) RequireAdmin() gin.HandlerFunc {
	return func(c *gin.Context) {
		u := CurrentUser(c)
		if u == nil || u.Role != "admin" {
			Abort(c, http.StatusForbidden, "需要管理员权限")
			return
		}
		c.Next()
	}
}

func CurrentUser(c *gin.Context) *models.User {
	v, ok := c.Get(userContextKey)
	if !ok {
		return nil
	}
	u, _ := v.(models.User)
	return &u
}

// ResolveUserIP fills the display location and returns the raw IP. The raw IP
// is only stored server-side and never serialised to clients.
func (d *Deps) ResolveUserIP(c *gin.Context, u *models.User) string {
	ip := c.ClientIP()
	if d.Geo != nil {
		u.IPLocation = d.Geo.Lookup(ip)
	}
	return ip
}

func (d *Deps) RememberUserIP(c *gin.Context, u *models.User) {
	ip := d.ResolveUserIP(c, u)
	if ip == "" || u.LastIP == ip {
		return
	}
	u.LastIP = ip
	_ = d.Store.SetUserIP(c.Request.Context(), u.ID, ip)
}

func ContextWithTimeout(c *gin.Context, dur time.Duration) (context.Context, context.CancelFunc) {
	return context.WithTimeout(c.Request.Context(), dur)
}

func Abort(c *gin.Context, status int, message string) {
	c.AbortWithStatusJSON(status, gin.H{"error": message})
}

func StoreError(c *gin.Context, err error) {
	switch {
	case errors.Is(err, store.ErrNotFound):
		Abort(c, http.StatusNotFound, "资源不存在")
	case errors.Is(err, store.ErrConflict):
		Abort(c, http.StatusConflict, "数据重复：同名作品或相同题干已存在")
	default:
		log.Printf("api error %s %s: %v", c.Request.Method, c.Request.URL.Path, err)
		Abort(c, http.StatusInternalServerError, "服务器开小差了，请稍后再试")
	}
}

// Activity records a player behavior event without changing the response on
// failure. Handlers call this for auditable actions (start/answer/finish/etc.).
func (d *Deps) Activity(c *gin.Context, u *models.User, event models.ActivityEvent) {
	if d == nil || d.Store == nil || event.EventType == "" {
		return
	}
	event.IP = c.ClientIP()
	if u != nil {
		id := u.ID
		event.UserID = &id
	}
	if err := d.Store.RecordActivity(c.Request.Context(), event); err != nil {
		log.Printf("record activity %s: %v", event.EventType, err)
	}
}
