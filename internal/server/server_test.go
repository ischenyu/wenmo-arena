package server

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
)

type fakeHub struct{}

func (fakeHub) HandleWebSocket(c *gin.Context) { c.Status(http.StatusNoContent) }
func (fakeHub) OnlineCount() int               { return 0 }

func TestRoutesAreMountedByFeatureModules(t *testing.T) {
	gin.SetMode(gin.TestMode)
	cfg := &config.Config{
		Env: "test", UploadDir: t.TempDir(), ServeWeb: false,
		AllowedOrigins: []string{"http://localhost"}, MaxUploadBytes: 1 << 20,
	}
	s := New(cfg, nil, auth.New("01234567890123456789012345678901", 0, 0), fakeHub{}, nil)
	routes := s.router.Routes()
	want := map[string]bool{
		"GET /api/config":               false,
		"GET /api/works":                false,
		"GET /api/books":                false,
		"POST /api/auth/login":          false,
		"POST /api/auth/guest":          false,
		"GET /api/auth/oauth/start":     false,
		"GET /api/auth/oauth/callback":  false,
		"POST /api/auth/oauth/exchange": false,
		"GET /api/users/:id":            false,
		"POST /api/practice":            false,
		"POST /api/face-to-face/local":  false,
		"GET /api/admin/stats":          false,
		"POST /api/admin/questions":     false,
		"GET /ws":                       false,
	}
	for _, route := range routes {
		key := route.Method + " " + route.Path
		if _, ok := want[key]; ok {
			want[key] = true
		}
	}
	for key, found := range want {
		if !found {
			t.Errorf("route %s is not registered", key)
		}
	}
}

func TestEmbeddedSPAIsServed(t *testing.T) {
	gin.SetMode(gin.TestMode)
	cfg := &config.Config{
		Env: "test", UploadDir: t.TempDir(), ServeWeb: true,
		AllowedOrigins: []string{"http://localhost"}, MaxUploadBytes: 1 << 20,
	}
	s := New(cfg, nil, auth.New("01234567890123456789012345678901", 0, 0), fakeHub{}, nil)
	if s.webFS == nil {
		t.Fatal("embedded frontend is missing")
	}
	rec := httptest.NewRecorder()
	s.router.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/", nil))
	if rec.Code != http.StatusOK {
		t.Fatalf("GET / = %d", rec.Code)
	}
	if got := rec.Header().Get("Cache-Control"); got != "no-cache" {
		t.Fatalf("index cache-control = %q", got)
	}
	rec = httptest.NewRecorder()
	s.router.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/api/config", nil))
	if rec.Code != http.StatusOK || !strings.Contains(rec.Body.String(), `"buildId":"`) {
		t.Fatalf("config response = %d %s", rec.Code, rec.Body.String())
	}
}

func TestMetricsRequiresAPIKey(t *testing.T) {
	gin.SetMode(gin.TestMode)
	cfg := &config.Config{
		Env: "test", UploadDir: t.TempDir(), ServeWeb: false, MetricsAPIKey: "secret-key",
		AllowedOrigins: []string{"http://localhost"}, MaxUploadBytes: 1 << 20,
	}
	s := New(cfg, nil, auth.New("01234567890123456789012345678901", 0, 0), fakeHub{}, nil)
	rec := httptest.NewRecorder()
	s.router.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/metrics", nil))
	if rec.Code != http.StatusUnauthorized {
		t.Fatalf("/metrics without key = %d", rec.Code)
	}
	req := httptest.NewRequest(http.MethodGet, "/metrics", nil)
	req.Header.Set("X-API-Key", "secret-key")
	rec = httptest.NewRecorder()
	s.router.ServeHTTP(rec, req)
	if rec.Code != http.StatusOK || !strings.Contains(rec.Body.String(), "wenmo_ws_online") {
		t.Fatalf("/metrics with key = %d %s", rec.Code, rec.Body.String())
	}
}

func TestSPADisabledReturnsJSON(t *testing.T) {
	gin.SetMode(gin.TestMode)
	cfg := &config.Config{
		Env: "test", UploadDir: t.TempDir(), ServeWeb: false,
		AllowedOrigins: []string{"http://localhost"}, MaxUploadBytes: 1 << 20,
	}
	s := New(cfg, nil, auth.New("01234567890123456789012345678901", 0, 0), fakeHub{}, nil)
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodGet, "/some-page", nil)
	s.router.ServeHTTP(rec, req)
	if rec.Code != http.StatusNotFound {
		t.Fatalf("status = %d, want 404", rec.Code)
	}
	if got := rec.Header().Get("Content-Type"); got != "application/json; charset=utf-8" {
		t.Fatalf("content-type = %q", got)
	}
}
