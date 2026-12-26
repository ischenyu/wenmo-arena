package main

import (
	"context"
	"errors"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/buildinfo"
	"wenmo-arena/internal/casdoor"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/iploc"
	"wenmo-arena/internal/modules/realtime"
	"wenmo-arena/internal/server"
	"wenmo-arena/internal/store"
	"wenmo-arena/migrations"
)

var version = "dev"

func main() {
	log.SetFlags(log.LstdFlags | log.Lshortfile)
	if buildinfo.CommitShort == "unknown" && version != "dev" {
		buildinfo.Commit = version
		buildinfo.CommitShort = version
	}
	log.Printf("语文大比拼 %s (%s) 启动中...", version, buildinfo.CommitShort)

	cfg, err := config.Load()
	if err != nil {
		log.Fatalf("配置错误: %v", err)
	}
	cfg.BuildVersion = version

	initCtx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()
	st, err := store.New(initCtx, cfg)
	if err != nil {
		log.Fatalf("数据库连接失败: %v", err)
	}
	defer st.Close()

	if cfg.AutoMigrate {
		if err := st.Migrate(initCtx, migrations.FS); err != nil {
			log.Fatalf("数据库迁移失败: %v", err)
		}
		log.Printf("数据库迁移完成")
	}
	if cfg.SeedAdmin {
		hash, err := auth.HashPassword(cfg.AdminPassword)
		if err != nil {
			log.Fatalf("管理员密码处理失败: %v", err)
		}
		created, err := st.SeedAdmin(initCtx, cfg.AdminUsername, cfg.AdminNickname, hash)
		if err != nil {
			log.Fatalf("初始化管理员失败: %v", err)
		}
		if created {
			log.Printf("已创建管理员账号: %s", cfg.AdminUsername)
		}
	}

	authSvc := auth.New(cfg.JWTSecret, cfg.TokenTTL, cfg.WSTicketTTL)
	geo := iploc.New(iploc.Config{
		Enabled: cfg.IPLocationEnabled,
		Path:    cfg.IPDBPath,
		URLs:    cfg.IPDBURLs,
		MaxAge:  cfg.IPDBMaxAge,
	})
	geo.Start(context.Background())
	hub := realtime.NewHub(cfg, st, authSvc, geo)
	hub.StartBackground(context.Background())
	api := server.New(cfg, st, authSvc, hub, geo)
	workerCtx, cancelWorker := context.WithCancel(context.Background())
	defer cancelWorker()
	if cfg.CasdoorSyncEnabled() {
		client := casdoor.New(casdoor.Config{
			APIURL:   cfg.CasdoorAPIURL,
			Org:      cfg.CasdoorOrg,
			App:      cfg.CasdoorApp,
			Username: cfg.CasdoorSyncUser,
			Password: cfg.CasdoorSyncPassword,
		})
		go casdoor.NewWorker(st, client).Run(workerCtx)
	}

	server := &http.Server{
		Addr:              cfg.Addr,
		Handler:           api.Router(),
		ReadHeaderTimeout: 10 * time.Second,
		IdleTimeout:       90 * time.Second,
	}

	go func() {
		log.Printf("HTTP/WebSocket 服务监听 %s", cfg.Addr)
		if err := server.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Fatalf("服务启动失败: %v", err)
		}
	}()

	stop := make(chan os.Signal, 1)
	signal.Notify(stop, syscall.SIGINT, syscall.SIGTERM)
	<-stop
	log.Printf("收到退出信号，正在优雅关闭...")
	cancelWorker()
	hub.Stop()
	shutdownCtx, cancelShutdown := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancelShutdown()
	if err := server.Shutdown(shutdownCtx); err != nil {
		log.Printf("HTTP 关闭异常: %v", err)
	}
	log.Printf("再见。")
}
