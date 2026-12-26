package config

import (
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"github.com/joho/godotenv"
)

// Config 是服务端的完整运行配置。所有配置项都可由环境变量覆盖，
// 开发环境可直接放在项目根目录的 .env 中。
type Config struct {
	Env                    string
	BuildVersion           string
	Addr                   string
	DatabaseURL            string
	DBMaxConns             int32
	AutoMigrate            bool
	SeedAdmin              bool
	AdminUsername          string
	AdminPassword          string
	AdminNickname          string
	JWTSecret              string
	TokenTTL               time.Duration
	WSTicketTTL            time.Duration
	AllowedOrigins         []string
	TrustedProxies         []string
	WebDist                string
	ServeWeb               bool
	FrontendBuildID        string
	GameMinPlayers         int
	GameMaxPlayers         int
	DefaultRounds          int
	DefaultSeconds         int
	STUNURLs               []string
	TURNURL                string
	TURNUsername           string
	TURNCredential         string
	ServerTimeZone         string
	MaxUploadBytes         int64
	VoiceFrameMaxLen       int
	RealtimeEnabled        bool
	Vercel                 bool
	AppBaseURL             string
	OAuthIssuer            string
	OAuthClientID          string
	OAuthClientSecret      string
	OAuthRedirectURL       string
	OAuthProviderName      string
	OAuthScopes            []string
	OAuthAutoRegister      bool
	CasdoorAPIURL          string
	CasdoorOrg             string
	CasdoorApp             string
	CasdoorSyncUser        string
	CasdoorSyncPassword    string
	SMTPHost               string
	SMTPPort               int
	SMTPTLS                bool
	SMTPUsername           string
	SMTPPassword           string
	MailFrom               string
	UploadDir              string
	IPLocationEnabled      bool
	IPDBPath               string
	IPDBURLs               []string
	IPDBMaxAge             time.Duration
	MetricsAPIKey          string
	GameHourlyLimit        int
	GameMinAnsweredPercent int
	LeaderboardMinGames    int
	LoadTestExemptIPs      []string
	LoadTestExemptAccounts []string
}

// Load 读取 .env（存在时）并构造配置。缺少关键配置时返回可读错误。
func Load() (*Config, error) {
	_ = godotenv.Load()
	_ = godotenv.Load(".env.local")

	isVercel := os.Getenv("VERCEL") != "" || os.Getenv("VERCEL_ENV") != "" || os.Getenv("VERCEL_URL") != ""
	cfg := &Config{
		Env:                 env("APP_ENV", "development"),
		Addr:                env("SERVER_ADDR", ":8080"),
		DatabaseURL:         os.Getenv("DATABASE_URL"),
		DBMaxConns:          int32(envInt("DB_MAX_CONNS", 20)),
		AutoMigrate:         envBool("AUTO_MIGRATE", true),
		SeedAdmin:           envBool("SEED_ADMIN", true),
		AdminUsername:       env("ADMIN_USERNAME", "admin"),
		AdminPassword:       env("ADMIN_PASSWORD", "Wenmo@2026"),
		AdminNickname:       env("ADMIN_NICKNAME", "管理员"),
		JWTSecret:           env("JWT_SECRET", ""),
		TokenTTL:            envDuration("TOKEN_TTL", 7*24*time.Hour),
		WSTicketTTL:         envDuration("WS_TICKET_TTL", 90*time.Second),
		AllowedOrigins:      envList("ALLOWED_ORIGINS", []string{"http://localhost:5173", "http://127.0.0.1:5173", "http://localhost:8080", "http://127.0.0.1:8080"}),
		TrustedProxies:      envList("TRUSTED_PROXIES", nil),
		WebDist:             env("WEB_DIST", ""),
		ServeWeb:            envBool("SERVE_WEB", true),
		FrontendBuildID:     env("FRONTEND_BUILD_ID", ""),
		GameMinPlayers:      envInt("GAME_MIN_PLAYERS", 2),
		GameMaxPlayers:      envInt("GAME_MAX_PLAYERS", 6),
		DefaultRounds:       envInt("GAME_DEFAULT_ROUNDS", 8),
		DefaultSeconds:      envInt("GAME_DEFAULT_SECONDS", 20),
		STUNURLs:            envList("STUN_URLS", []string{"stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478"}),
		TURNURL:             os.Getenv("TURN_URL"),
		TURNUsername:        os.Getenv("TURN_USERNAME"),
		TURNCredential:      os.Getenv("TURN_CREDENTIAL"),
		ServerTimeZone:      env("TZ", "Asia/Shanghai"),
		MaxUploadBytes:      envInt64("MAX_UPLOAD_BYTES", 32<<20),
		VoiceFrameMaxLen:    envInt("VOICE_FRAME_MAX_BYTES", 4096),
		RealtimeEnabled:     envBool("REALTIME_ENABLED", true),
		Vercel:              isVercel,
		AppBaseURL:          env("APP_BASE_URL", "http://localhost:8088"),
		OAuthIssuer:         env("OAUTH_ISSUER", ""),
		OAuthClientID:       env("OAUTH_CLIENT_ID", ""),
		OAuthClientSecret:   env("OAUTH_CLIENT_SECRET", ""),
		OAuthRedirectURL:    env("OAUTH_REDIRECT_URL", ""),
		OAuthProviderName:   env("OAUTH_PROVIDER_NAME", "OAuth"),
		OAuthScopes:         envList("OAUTH_SCOPES", []string{"openid", "profile", "email"}),
		OAuthAutoRegister:   envBool("OAUTH_AUTO_REGISTER", false),
		CasdoorAPIURL:       env("CASDOOR_API_URL", ""),
		CasdoorOrg:          env("CASDOOR_ORG", ""),
		CasdoorApp:          env("CASDOOR_APP", ""),
		CasdoorSyncUser:     env("CASDOOR_SYNC_USER", ""),
		CasdoorSyncPassword: os.Getenv("CASDOOR_SYNC_PASSWORD"),
		SMTPHost:            env("SMTP_HOST", ""),
		SMTPPort:            envInt("SMTP_PORT", 587),
		SMTPTLS:             envBool("SMTP_TLS", false),
		SMTPUsername:        env("SMTP_USERNAME", ""),
		SMTPPassword:        os.Getenv("SMTP_PASSWORD"),
		MailFrom:            env("MAIL_FROM", ""),
		UploadDir:           env("UPLOAD_DIR", "data/uploads"),
		IPLocationEnabled:   envBool("IP_LOCATION_ENABLED", true),
		IPDBPath:            env("IP_DB_PATH", "data/ip2region_v4.xdb"),
		IPDBURLs: envList("IP_DB_URLS", []string{
			"https://fastly.jsdelivr.net/gh/lionsoul2014/ip2region@master/data/ip2region_v4.xdb",
			"https://gcore.jsdelivr.net/gh/lionsoul2014/ip2region@master/data/ip2region_v4.xdb",
			"https://testingcf.jsdelivr.net/gh/lionsoul2014/ip2region@master/data/ip2region_v4.xdb",
			"https://raw.githubusercontent.com/lionsoul2014/ip2region/master/data/ip2region_v4.xdb",
		}),
		IPDBMaxAge:             envDuration("IP_DB_MAX_AGE", 7*24*time.Hour),
		MetricsAPIKey:          env("METRICS_API_KEY", ""),
		GameHourlyLimit:        envInt("GAME_HOURLY_LIMIT", 30),
		GameMinAnsweredPercent: envInt("GAME_MIN_ANSWERED_PERCENT", 50),
		LeaderboardMinGames:    envInt("LEADERBOARD_MIN_GAMES", 5),
		LoadTestExemptIPs:      envList("LOADTEST_EXEMPT_IPS", nil),
		LoadTestExemptAccounts: envList("LOADTEST_EXEMPT_ACCOUNTS", nil),
	}

	if isVercel {
		if os.Getenv("APP_ENV") == "" {
			cfg.Env = "production"
		}
		if os.Getenv("SERVER_ADDR") == "" {
			cfg.Addr = ":" + env("PORT", "3000")
		}
		if cfg.DBMaxConns > 5 {
			cfg.DBMaxConns = 5
		}
		if os.Getenv("IP_DB_PATH") == "" {
			cfg.IPDBPath = filepath.Join(os.TempDir(), "ip2region_v4.xdb")
		}
	}
	if cfg.DatabaseURL == "" {
		for _, key := range []string{"POSTGRES_URL", "POSTGRES_PRISMA_URL", "POSTGRES_URL_NON_POOLING", "DB_DSN"} {
			if v := strings.TrimSpace(os.Getenv(key)); v != "" {
				cfg.DatabaseURL = v
				break
			}
		}
	}
	if cfg.DatabaseURL == "" {
		return nil, fmt.Errorf("DATABASE_URL 未配置")
	}
	if cfg.JWTSecret == "" {
		if cfg.Env == "production" {
			return nil, fmt.Errorf("生产环境必须配置 JWT_SECRET（至少 32 个字符）")
		}
		cfg.JWTSecret = "wenmo-arena-development-secret-change-me"
	}
	if len(cfg.JWTSecret) < 32 && cfg.Env == "production" {
		return nil, fmt.Errorf("JWT_SECRET 至少需要 32 个字符")
	}
	if cfg.AdminPassword == "" && cfg.SeedAdmin {
		return nil, fmt.Errorf("ADMIN_PASSWORD 不能为空")
	}
	if cfg.GameMinPlayers < 2 {
		cfg.GameMinPlayers = 2
	}
	if cfg.GameMaxPlayers < cfg.GameMinPlayers {
		cfg.GameMaxPlayers = cfg.GameMinPlayers
	}
	if cfg.GameMaxPlayers > 8 {
		cfg.GameMaxPlayers = 8
	}
	if cfg.DefaultRounds < 1 {
		cfg.DefaultRounds = 8
	}
	if cfg.DefaultSeconds < 5 {
		cfg.DefaultSeconds = 20
	}
	cfg.AllowedOrigins = compact(cfg.AllowedOrigins)
	cfg.STUNURLs = compact(cfg.STUNURLs)
	cfg.IPDBURLs = compact(cfg.IPDBURLs)
	cfg.LoadTestExemptIPs = compact(cfg.LoadTestExemptIPs)
	cfg.LoadTestExemptAccounts = compact(cfg.LoadTestExemptAccounts)
	cfg.OAuthIssuer = strings.TrimRight(strings.TrimSpace(cfg.OAuthIssuer), "/")
	cfg.OAuthScopes = compact(cfg.OAuthScopes)
	cfg.CasdoorAPIURL = strings.TrimRight(strings.TrimSpace(cfg.CasdoorAPIURL), "/")
	if cfg.CasdoorAPIURL == "" {
		cfg.CasdoorAPIURL = cfg.OAuthIssuer
	}
	if cfg.OAuthRedirectURL == "" && strings.TrimSpace(cfg.AppBaseURL) != "" {
		cfg.OAuthRedirectURL = strings.TrimRight(cfg.AppBaseURL, "/") + "/api/auth/oauth/callback"
	}
	if cfg.IPDBMaxAge <= 0 {
		cfg.IPDBMaxAge = 7 * 24 * time.Hour
	}
	if cfg.GameHourlyLimit <= 0 {
		cfg.GameHourlyLimit = 30
	}
	if cfg.GameMinAnsweredPercent < 1 || cfg.GameMinAnsweredPercent > 100 {
		cfg.GameMinAnsweredPercent = 50
	}
	if cfg.LeaderboardMinGames < 1 {
		cfg.LeaderboardMinGames = 5
	}
	return cfg, nil
}

// OAuthEnabled reports whether the external identity provider is fully
// configured. Leaving any of the three required values empty keeps the
// password login flow unchanged and hides the OAuth button.
func (c *Config) OAuthEnabled() bool {
	return c != nil && c.OAuthIssuer != "" && c.OAuthClientID != "" &&
		c.OAuthClientSecret != "" && c.OAuthRedirectURL != ""
}

// CasdoorSyncEnabled reports whether the game can provision matching Casdoor
// accounts and password hashes for registrations and password resets.
func (c *Config) CasdoorSyncEnabled() bool {
	return c != nil && c.OAuthEnabled() && c.CasdoorAPIURL != "" &&
		c.CasdoorOrg != "" && c.CasdoorApp != "" &&
		c.CasdoorSyncUser != "" && c.CasdoorSyncPassword != ""
}

func env(key, fallback string) string {
	if v := strings.TrimSpace(os.Getenv(key)); v != "" {
		return v
	}
	return fallback
}

func envInt(key string, fallback int) int {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	n, err := strconv.Atoi(v)
	if err != nil {
		return fallback
	}
	return n
}

func envInt64(key string, fallback int64) int64 {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	n, err := strconv.ParseInt(v, 10, 64)
	if err != nil {
		return fallback
	}
	return n
}

func envBool(key string, fallback bool) bool {
	v := strings.TrimSpace(strings.ToLower(os.Getenv(key)))
	if v == "" {
		return fallback
	}
	return v == "1" || v == "true" || v == "yes" || v == "on"
}

func envDuration(key string, fallback time.Duration) time.Duration {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	d, err := time.ParseDuration(v)
	if err != nil {
		return fallback
	}
	return d
}

func envList(key string, fallback []string) []string {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	return strings.Split(v, ",")
}

func compact(in []string) []string {
	out := make([]string, 0, len(in))
	for _, v := range in {
		if v = strings.TrimSpace(v); v != "" {
			out = append(out, v)
		}
	}
	return out
}
