// Package server is the composition root: it wires feature modules into one
// Gin engine, but contains no business handlers itself. The frontend is
// optional here (SERVE_WEB=false), so the API can be deployed separately from
// the static SPA.
package server

import (
	"crypto/subtle"
	"io/fs"
	"log"
	"net/http"
	"os"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/iploc"
	"wenmo-arena/internal/mailer"
	"wenmo-arena/internal/metrics"
	"wenmo-arena/internal/modules/account"
	"wenmo-arena/internal/modules/admin"
	"wenmo-arena/internal/modules/catalog"
	"wenmo-arena/internal/modules/clientlog"
	"wenmo-arena/internal/modules/duel"
	"wenmo-arena/internal/modules/practice"
	"wenmo-arena/internal/modules/system"
	"wenmo-arena/internal/store"
	"wenmo-arena/internal/webui"
)

// WSHandler is implemented by realtime.Hub. Keeping this interface here means
// the HTTP layer never depends on room internals.
type WSHandler interface {
	HandleWebSocket(c *gin.Context)
	OnlineCount() int
}

type Server struct {
	cfg     *config.Config
	router  *gin.Engine
	webFS   fs.FS
	metrics *metrics.Metrics
}

func New(cfg *config.Config, st *store.Store, authSvc *auth.Service, hub WSHandler, geo *iploc.Service) *Server {
	if cfg.Env == "production" {
		gin.SetMode(gin.ReleaseMode)
	}
	if err := os.MkdirAll(cfg.UploadDir, 0o755); err != nil {
		log.Printf("创建上传目录失败: %v", err)
	}

	webFS := resolveWebFS(cfg.WebDist)
	deps := httpx.NewDeps(cfg, st, authSvc, mailer.New(mailer.Config{
		Host: cfg.SMTPHost, Port: cfg.SMTPPort, TLS: cfg.SMTPTLS,
		Username: cfg.SMTPUsername, Password: cfg.SMTPPassword,
		From: cfg.MailFrom, BaseURL: cfg.AppBaseURL,
	}), geo, hub.OnlineCount)
	if cfg.FrontendBuildID != "" {
		deps.BuildID = cfg.FrontendBuildID
	} else {
		deps.BuildID = webui.BuildID(webFS)
	}

	mon := metrics.New(st, hub.OnlineCount)
	if setter, ok := hub.(interface{ SetMetrics(*metrics.Metrics) }); ok {
		setter.SetMetrics(mon)
	}
	s := &Server{cfg: cfg, webFS: webFS, metrics: mon}
	s.router = s.buildRouter(deps, hub)
	return s
}

func (s *Server) Router() http.Handler { return s.router }

func (s *Server) buildRouter(deps *httpx.Deps, hub WSHandler) *gin.Engine {
	r := gin.New()
	r.Use(deps.RequestLogger(), gin.Recovery(), s.metrics.GinMiddleware(), httpx.SecurityHeaders(), deps.CORS(), httpx.StaticCacheHeaders())
	if len(s.cfg.TrustedProxies) > 0 {
		_ = r.SetTrustedProxies(s.cfg.TrustedProxies)
	} else {
		_ = r.SetTrustedProxies(nil)
	}
	r.MaxMultipartMemory = s.cfg.MaxUploadBytes
	r.Use(deps.AntiScript())

	r.GET("/ws", hub.HandleWebSocket)
	if s.cfg.MetricsAPIKey != "" {
		r.GET("/metrics", metricsAuth(s.cfg.MetricsAPIKey), gin.WrapH(s.metrics.Handler()))
	}
	r.Static("/uploads", s.cfg.UploadDir)

	api := r.Group("/api")
	system.New(deps).Register(api)
	catalog.New(deps).Register(api)
	account.New(deps).Register(api)
	practice.New(deps).Register(api)
	duel.New(deps).Register(api)
	clientlog.New(deps).Register(api)
	admin.New(deps).Register(api)

	s.mountWeb(r)
	return r
}

func resolveWebFS(dist string) fs.FS {
	if dist = strings.TrimSpace(dist); dist != "" {
		if stat, err := os.Stat(dist); err == nil && stat.IsDir() {
			return os.DirFS(dist)
		}
		log.Printf("WEB_DIST=%s 不可用", dist)
	}
	embedded, err := webui.Dist()
	if err != nil {
		log.Printf("内置前端不可用: %v", err)
		return nil
	}
	return embedded
}

// mountWeb serves the SPA only when SERVE_WEB is enabled. When disabled, the
// API remains fully usable behind Nginx/Vercel and unknown routes return JSON.
func (s *Server) mountWeb(r *gin.Engine) {
	if !s.cfg.ServeWeb {
		r.NoRoute(func(c *gin.Context) {
			c.JSON(http.StatusNotFound, gin.H{"error": "接口不存在"})
		})
		return
	}
	webFS := s.webFS
	if webFS == nil {
		log.Printf("前端资源不可用，仅提供 API")
		r.NoRoute(apiNotFound)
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
	if _, err := fs.Stat(webFS, "index.html"); err != nil {
		log.Printf("未找到前端 index.html，仅提供 API: %v", err)
		r.NoRoute(apiNotFound)
		return
	}
	r.NoRoute(func(c *gin.Context) {
		path := c.Request.URL.Path
		if strings.HasPrefix(path, "/api/") || path == "/ws" {
			apiNotFound(c)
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

func metricsAuth(key string) gin.HandlerFunc {
	return func(c *gin.Context) {
		provided := c.GetHeader("X-API-Key")
		if provided == "" {
			provided = strings.TrimPrefix(c.GetHeader("Authorization"), "Bearer ")
		}
		if subtle.ConstantTimeCompare([]byte(provided), []byte(key)) != 1 {
			c.AbortWithStatusJSON(http.StatusUnauthorized, gin.H{"error": "无效的监控 API Key"})
			return
		}
		c.Next()
	}
}

func apiNotFound(c *gin.Context) {
	c.JSON(http.StatusNotFound, gin.H{"error": "接口不存在"})
}
