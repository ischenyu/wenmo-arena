package httpx

import (
	"log"
	"net/http"
	"strings"
	"sync"
	"time"

	"github.com/gin-gonic/gin"
)

// RequestLogger logs method/path/status/duration. Query strings are omitted
// because they can contain one-time WebSocket tickets.
func (d *Deps) RequestLogger() gin.HandlerFunc {
	return func(c *gin.Context) {
		start := time.Now()
		c.Next()
		log.Printf("%s %s %d %s", c.Request.Method, c.Request.URL.Path, c.Writer.Status(), time.Since(start).Round(time.Millisecond))
	}
}

func SecurityHeaders() gin.HandlerFunc {
	return func(c *gin.Context) {
		c.Header("X-Content-Type-Options", "nosniff")
		c.Header("X-Frame-Options", "SAMEORIGIN")
		c.Header("Referrer-Policy", "strict-origin-when-cross-origin")
		c.Header("Permissions-Policy", "camera=(), geolocation=(), microphone=(self)")
		c.Header("Cross-Origin-Opener-Policy", "same-origin")
		c.Next()
	}
}

func (d *Deps) CORS() gin.HandlerFunc {
	allowed := map[string]bool{}
	wildcard := false
	for _, o := range d.Config.AllowedOrigins {
		if o == "*" {
			wildcard = true
		}
		allowed[o] = true
	}
	return func(c *gin.Context) {
		origin := c.GetHeader("Origin")
		if origin != "" && (wildcard || allowed[origin]) {
			c.Header("Access-Control-Allow-Origin", origin)
			c.Header("Vary", "Origin")
			c.Header("Access-Control-Allow-Credentials", "true")
			c.Header("Access-Control-Allow-Headers", "Authorization, Content-Type")
			c.Header("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS")
			c.Header("Access-Control-Max-Age", "600")
		}
		if c.Request.Method == http.MethodOptions {
			c.AbortWithStatus(http.StatusNoContent)
			return
		}
		c.Next()
	}
}

// StaticCacheHeaders gives content-hashed assets a long cache lifetime while
// leaving index.html to the SPA fallback (no-cache).
func StaticCacheHeaders() gin.HandlerFunc {
	return func(c *gin.Context) {
		path := c.Request.URL.Path
		switch {
		case strings.HasPrefix(path, "/assets/"):
			c.Header("Cache-Control", "public, max-age=31536000, immutable")
		case strings.HasPrefix(path, "/audio/"):
			c.Header("Cache-Control", "public, max-age=86400")
		case strings.HasPrefix(path, "/uploads/"):
			c.Header("Cache-Control", "public, max-age=2592000, immutable")
		}
		c.Next()
	}
}

// ---------- per-route rate limiting ----------

type rateLimiter struct {
	mu      sync.Mutex
	buckets map[string][]time.Time
}

func newRateLimiter() *rateLimiter {
	return &rateLimiter{buckets: make(map[string][]time.Time)}
}

func (l *rateLimiter) allow(key string, limit int, window time.Duration) bool {
	now := time.Now()
	l.mu.Lock()
	defer l.mu.Unlock()
	items := l.buckets[key]
	cutoff := now.Add(-window)
	kept := items[:0]
	for _, t := range items {
		if t.After(cutoff) {
			kept = append(kept, t)
		}
	}
	if len(kept) >= limit {
		l.buckets[key] = kept
		return false
	}
	l.buckets[key] = append(kept, now)
	return true
}

func (d *Deps) RateLimit(scope string, limit int, window time.Duration) gin.HandlerFunc {
	return func(c *gin.Context) {
		if d.IsLoadTestExempt(c) {
			c.Next()
			return
		}
		if !d.limiter.allow(scope+":"+c.ClientIP(), limit, window) {
			Abort(c, http.StatusTooManyRequests, "操作过于频繁，请稍后再试")
			return
		}
		c.Next()
	}
}
