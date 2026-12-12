package httpapi

import (
	"errors"
	"io/fs"
	"log"
	"net/http"
	"os"
	"strings"
	"sync"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/iploc"
	"wenmo-arena/internal/mailer"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/store"
	"wenmo-arena/internal/webui"
)

const userContextKey = "currentUser"

type API struct {
	cfg     *config.Config
	store   *store.Store
	auth    *auth.Service
	router  *gin.Engine
	hub     WSHandler
	limit   *rateLimiter
	mail    *mailer.Mailer
	guard   *requestGuard
	geo     *iploc.Service
	buildID string
}

// WSHandler 由 realtime.Hub 实现，避免 httpapi 直接依赖房间实现细节。
type WSHandler interface {
	HandleWebSocket(c *gin.Context)
	OnlineCount() int
}

func New(cfg *config.Config, st *store.Store, authSvc *auth.Service, hub WSHandler, geo *iploc.Service) *API {
	if cfg.Env == "production" {
		gin.SetMode(gin.ReleaseMode)
	}
	a := &API{
		cfg:   cfg,
		store: st,
		auth:  authSvc,
		hub:   hub,
		limit: newRateLimiter(),
		guard: newRequestGuard(),
		geo:   geo,
		mail: mailer.New(mailer.Config{
			Host: cfg.SMTPHost, Port: cfg.SMTPPort, TLS: cfg.SMTPTLS,
			Username: cfg.SMTPUsername, Password: cfg.SMTPPassword,
			From: cfg.MailFrom, BaseURL: cfg.AppBaseURL,
		}),
	}
	if err := os.MkdirAll(cfg.UploadDir, 0o755); err != nil {
		log.Printf("创建上传目录失败: %v", err)
	}
	a.router = a.buildRouter()
	return a
}

func (a *API) Router() http.Handler { return a.router }

func (a *API) buildRouter() *gin.Engine {
	r := gin.New()
	r.Use(a.requestLogger(), gin.Recovery(), a.securityHeaders(), a.cors(), a.staticCacheHeaders())
	if len(a.cfg.TrustedProxies) > 0 {
		_ = r.SetTrustedProxies(a.cfg.TrustedProxies)
	} else {
		_ = r.SetTrustedProxies(nil)
	}
	r.MaxMultipartMemory = a.cfg.MaxUploadBytes

	r.Use(a.antiScript())

	r.GET("/api/health", a.health)
	r.GET("/api/meta", a.meta)
	r.GET("/api/config", a.publicConfig)
	r.GET("/api/subjects", a.subjects)
	r.GET("/api/books", a.books)
	r.GET("/api/works", a.listWorks)
	r.GET("/api/works/:id", a.getWork)
	r.GET("/api/works/:id/questions", a.publicQuestions)
	r.GET("/api/question-types", a.questionTypes)
	r.GET("/api/leaderboard", a.leaderboard)
	r.GET("/api/users/:id", a.publicUser)
	r.GET("/api/announcements", a.publicAnnouncements)
	r.GET("/ws", a.hub.HandleWebSocket)

	api := r.Group("/api")
	{
		authGroup := api.Group("/auth")
		{
			authGroup.POST("/register", a.rateLimit("register", 10, time.Hour), a.register)
			authGroup.POST("/login", a.rateLimit("login", 30, 10*time.Minute), a.login)
			authGroup.POST("/guest", a.rateLimit("guest", 60, 10*time.Minute), a.guest)
			authGroup.PATCH("/email", a.requireAuth(), a.bindEmail)
			authGroup.POST("/email/resend", a.requireAuth(), a.resendEmailVerification)
			authGroup.POST("/verify-email", a.rateLimit("verify-email", 30, time.Hour), a.verifyEmail)
			authGroup.POST("/forgot-password", a.rateLimit("forgot", 10, time.Hour), a.forgotPassword)
			authGroup.POST("/reset-password", a.rateLimit("reset", 20, time.Hour), a.resetPassword)
			authGroup.POST("/avatar", a.requireAuth(), a.uploadAvatar)
			authGroup.GET("/me", a.requireAuth(), a.me)
			authGroup.POST("/logout", a.requireAuth(), a.logout)
			authGroup.POST("/ws-ticket", a.requireAuth(), a.wsTicket)
			authGroup.GET("/voice-ice", a.requireAuth(), a.voiceICE)
			authGroup.PATCH("/profile", a.requireAuth(), a.updateProfile)
			authGroup.GET("/history", a.requireAuth(), a.history)
		}

		practice := api.Group("/practice", a.requireAuth())
		{
			practice.POST("", a.rateLimit("practice", 60, 10*time.Minute), a.startPractice)
			practice.GET("/:id", a.getPractice)
			practice.POST("/:id/answer", a.answerPractice)
		}

		face := api.Group("/face-to-face", a.requireAuth())
		{
			face.POST("", a.rateLimit("face", 40, 10*time.Minute), a.startFaceMatch)
			face.POST("/local", a.rateLimit("face-local", 60, 10*time.Minute), a.startLocalFaceMatch)
			face.GET("/:id", a.getFaceMatch)
			face.POST("/:id/answer", a.answerFaceMatch)
			face.POST("/:id/ready", a.readyFaceMatch)
		}

		admin := api.Group("/admin", a.requireAuth(), a.requireAdmin())
		{
			admin.GET("/stats", a.adminStats)
			admin.GET("/announcements", a.adminAnnouncements)
			admin.POST("/announcements", a.createAnnouncement)
			admin.PATCH("/announcements/:id", a.updateAnnouncement)
			admin.DELETE("/announcements/:id", a.deleteAnnouncement)
			admin.GET("/security-events", a.securityEvents)
			admin.GET("/works", a.adminListWorks)
			admin.POST("/works", a.adminCreateWork)
			admin.PUT("/works/:id", a.adminUpdateWork)
			admin.DELETE("/works/:id", a.adminDeleteWork)
			admin.GET("/questions", a.adminListQuestions)
			admin.POST("/questions", a.adminCreateQuestion)
			admin.PUT("/questions/:id", a.adminUpdateQuestion)
			admin.DELETE("/questions/:id", a.adminDeleteQuestion)
			admin.GET("/users", a.adminListUsers)
			admin.PATCH("/users/:id", a.adminUpdateUser)
		}
	}

	r.Static("/uploads", a.cfg.UploadDir)
	a.mountWeb(r)
	return r
}

func (a *API) mountWeb(r *gin.Engine) {
	var webFS fs.FS
	if dist := strings.TrimSpace(a.cfg.WebDist); dist != "" {
		if stat, err := os.Stat(dist); err == nil && stat.IsDir() {
			webFS = os.DirFS(dist)
		} else {
			log.Printf("WEB_DIST=%s 不可用，回退到内置前端", dist)
		}
	}
	if webFS == nil {
		embedded, err := webui.Dist()
		if err != nil {
			log.Printf("内置前端不可用: %v", err)
			return
		}
		webFS = embedded
	}
	a.buildID = webui.BuildID(webFS)
	if _, err := fs.Stat(webFS, "index.html"); err != nil {
		log.Printf("未找到前端 index.html，仅提供 API: %v", err)
		return
	}
	for _, dir := range []string{"assets", "audio"} {
		sub, err := fs.Sub(webFS, dir)
		if err != nil {
			continue
		}
		r.StaticFS("/"+dir, http.FS(sub))
	}
	r.GET("/favicon.svg", func(c *gin.Context) {
		data, err := fs.ReadFile(webFS, "favicon.svg")
		if err != nil {
			c.Status(http.StatusNotFound)
			return
		}
		c.Header("Cache-Control", "public, max-age=86400")
		c.Data(http.StatusOK, "image/svg+xml", data)
	})
	r.NoRoute(func(c *gin.Context) {
		path := c.Request.URL.Path
		if strings.HasPrefix(path, "/api/") || path == "/ws" {
			c.JSON(http.StatusNotFound, gin.H{"error": "接口不存在"})
			return
		}
		if strings.HasPrefix(path, "/assets/") || strings.HasPrefix(path, "/audio/") || path == "/favicon.svg" {
			c.Status(http.StatusNotFound)
			return
		}
		index, err := fs.ReadFile(webFS, "index.html")
		if err != nil {
			c.Status(http.StatusNotFound)
			return
		}
		c.Header("Cache-Control", "no-cache")
		c.Data(http.StatusOK, "text/html; charset=utf-8", index)
	})
}

func (a *API) requestLogger() gin.HandlerFunc {
	return func(c *gin.Context) {
		start := time.Now()
		c.Next()
		// 查询串可能包含一次性 WebSocket 票据，日志中一律省略。
		log.Printf("%s %s %d %s", c.Request.Method, c.Request.URL.Path, c.Writer.Status(), time.Since(start).Round(time.Millisecond))
	}
}

// staticCacheHeaders 让带内容哈希的静态资源长期缓存，减少重复下载；
// index.html 仍由 SPA fallback 设置 no-cache，保证版本检测能拿到最新入口。
func (a *API) staticCacheHeaders() gin.HandlerFunc {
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

func (a *API) securityHeaders() gin.HandlerFunc {
	return func(c *gin.Context) {
		c.Header("X-Content-Type-Options", "nosniff")
		c.Header("X-Frame-Options", "SAMEORIGIN")
		c.Header("Referrer-Policy", "strict-origin-when-cross-origin")
		c.Header("Permissions-Policy", "camera=(), geolocation=(), microphone=(self)")
		c.Header("Cross-Origin-Opener-Policy", "same-origin")
		c.Next()
	}
}

func (a *API) cors() gin.HandlerFunc {
	allowed := map[string]bool{}
	wildcard := false
	for _, o := range a.cfg.AllowedOrigins {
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

func (a *API) requireAuth() gin.HandlerFunc {
	return func(c *gin.Context) {
		raw := strings.TrimSpace(strings.TrimPrefix(c.GetHeader("Authorization"), "Bearer "))
		if raw == "" {
			abort(c, http.StatusUnauthorized, "请先登录")
			return
		}
		claims, err := a.auth.ParseAccessToken(raw)
		if err != nil {
			abort(c, http.StatusUnauthorized, "登录状态已失效，请重新登录")
			return
		}
		u, err := a.store.GetUserByID(c.Request.Context(), claims.UserID)
		if err != nil {
			abort(c, http.StatusUnauthorized, "账号不存在")
			return
		}
		if u.Status != "active" {
			msg := "账号已被停用"
			if u.BanReason != "" {
				msg += "：" + u.BanReason
			}
			abort(c, http.StatusForbidden, msg)
			return
		}
		a.rememberUserIP(c, &u)
		c.Set(userContextKey, u)
		c.Next()
	}
}

func (a *API) requireAdmin() gin.HandlerFunc {
	return func(c *gin.Context) {
		u := currentUser(c)
		if u == nil || u.Role != "admin" {
			abort(c, http.StatusForbidden, "需要管理员权限")
			return
		}
		c.Next()
	}
}

func currentUser(c *gin.Context) *models.User {
	v, ok := c.Get(userContextKey)
	if !ok {
		return nil
	}
	u, _ := v.(models.User)
	return &u
}

func abort(c *gin.Context, status int, message string) {
	c.AbortWithStatusJSON(status, gin.H{"error": message})
}

func writeStoreError(c *gin.Context, err error) {
	switch {
	case errors.Is(err, store.ErrNotFound):
		abort(c, http.StatusNotFound, "资源不存在")
	case errors.Is(err, store.ErrConflict):
		abort(c, http.StatusConflict, "数据重复：同名作品或相同题干已存在")
	default:
		log.Printf("api error %s %s: %v", c.Request.Method, c.Request.URL.Path, err)
		abort(c, http.StatusInternalServerError, "服务器开小差了，请稍后再试")
	}
}

// rateLimiter 是进程内滑动窗口限流器，单实例部署足够；多实例可换成 Redis。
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

func (a *API) rateLimit(scope string, limit int, window time.Duration) gin.HandlerFunc {
	return func(c *gin.Context) {
		if !a.limit.allow(scope+":"+c.ClientIP(), limit, window) {
			abort(c, http.StatusTooManyRequests, "操作过于频繁，请稍后再试")
			return
		}
		c.Next()
	}
}
