package httpapi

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

// antiScript is a cheap per-user/IP request-rate circuit breaker. It is not a
// substitute for the per-route limiter; it catches clients replaying endpoints
// at machine speed and disables the account.
func (a *API) antiScript() gin.HandlerFunc {
	return func(c *gin.Context) {
		if !strings.HasPrefix(c.Request.URL.Path, "/api/") {
			c.Next()
			return
		}
		raw := c.GetHeader("Authorization")
		raw = trimBearer(raw)
		var userID int64
		var role string
		key := "ip:" + c.ClientIP()
		if raw != "" {
			if claims, err := a.auth.ParseAccessToken(raw); err == nil {
				userID = claims.UserID
				role = claims.Role
				key = "u:" + formatID(userID)
			}
		}
		_, over := a.guard.hit(key, 120, 60*time.Second)
		if !over {
			c.Next()
			return
		}
		if userID > 0 && role != "admin" && a.guard.markBanned(userID) {
			reason := "请求频率异常，疑似脚本"
			_ = a.store.DisableUser(c.Request.Context(), userID, reason)
			_ = a.store.RecordSecurityEvent(c.Request.Context(), &userID, "rate_limit", reason, c.ClientIP())
		}
		c.Header("Retry-After", "10")
		abort(c, http.StatusTooManyRequests, "请求过于频繁，请稍后再试")
	}
}

func trimBearer(raw string) string {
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
