package httpx

import (
	"net/http"
	"strings"
	"sync"
	"time"

	"github.com/gin-gonic/gin"
)

type guardWindow struct {
	start time.Time
	count int
}

type requestGuard struct {
	mu      sync.Mutex
	windows map[string]*guardWindow
	banned  map[int64]time.Time
}

func newRequestGuard() *requestGuard {
	return &requestGuard{windows: map[string]*guardWindow{}, banned: map[int64]time.Time{}}
}

func (g *requestGuard) hit(key string, limit int, window time.Duration) (int, bool) {
	g.mu.Lock()
	defer g.mu.Unlock()
	now := time.Now()
	w := g.windows[key]
	if w == nil || now.Sub(w.start) > window {
		w = &guardWindow{start: now}
		g.windows[key] = w
	}
	w.count++
	return w.count, w.count > limit
}

func (g *requestGuard) markBanned(userID int64) bool {
	g.mu.Lock()
	defer g.mu.Unlock()
	if _, ok := g.banned[userID]; ok {
		return false
	}
	g.banned[userID] = time.Now()
	return true
}

// AntiScript is a cheap per-user/IP request-rate circuit breaker. It is not a
// substitute for per-route limiting; it catches machine-speed replay and
// disables abusive accounts.
func (d *Deps) AntiScript() gin.HandlerFunc {
	return func(c *gin.Context) {
		if !strings.HasPrefix(c.Request.URL.Path, "/api/") {
			c.Next()
			return
		}
		if d.IsLoadTestExempt(c) {
			c.Next()
			return
		}
		raw := TrimBearer(c.GetHeader("Authorization"))
		var userID int64
		var role string
		key := "ip:" + c.ClientIP()
		if raw != "" {
			if claims, err := d.Auth.ParseAccessToken(raw); err == nil {
				userID = claims.UserID
				role = claims.Role
				key = "u:" + formatID(userID)
			}
		}
		if _, over := d.guard.hit(key, 120, 60*time.Second); !over {
			c.Next()
			return
		}
		if userID > 0 && role != "admin" && d.guard.markBanned(userID) {
			reason := "请求频率异常，疑似脚本"
			_ = d.Store.DisableUser(c.Request.Context(), userID, reason)
			_ = d.Store.RecordSecurityEvent(c.Request.Context(), &userID, "rate_limit", reason, c.ClientIP())
		}
		c.Header("Retry-After", "10")
		Abort(c, http.StatusTooManyRequests, "请求过于频繁，请稍后再试")
	}
}

func TrimBearer(raw string) string {
	const prefix = "Bearer "
	if len(raw) > len(prefix) && raw[:len(prefix)] == prefix {
		return raw[len(prefix):]
	}
	return ""
}

func formatID(id int64) string {
	const digits = "0123456789"
	if id == 0 {
		return "0"
	}
	buf := [20]byte{}
	i := len(buf)
	for id > 0 {
		i--
		buf[i] = digits[id%10]
		id /= 10
	}
	return string(buf[i:])
}
