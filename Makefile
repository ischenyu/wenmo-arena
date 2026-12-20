SHELL := /bin/bash
VERSION ?= $(shell git rev-parse --short HEAD 2>/dev/null || echo 1.2.0)
GIT_BUILD_LDFLAGS := $(shell python3 scripts/git_build_info.py --format ldflags 2>/dev/null)
BUILD_COMMIT := $(shell git rev-parse HEAD 2>/dev/null || echo unknown)
BUILD_COMMIT_SHORT := $(shell git rev-parse --short HEAD 2>/dev/null || echo unknown)
BUILD_COMMIT_DATE := $(shell git show -s --format=%cI HEAD 2>/dev/null)
BUILD_RELEASES_B64 := $(shell python3 scripts/git_build_info.py --format releases-b64 2>/dev/null)
BINARY := bin/wenmo-arena

.PHONY: help setup dev-server dev-web build build-web build-server build-linux-amd64 test lint fmt vet check docker-build docker-up docker-down clean loadtest

help:
	@echo "语文大比拼 · 常用命令"
	@echo "  make setup        安装前端依赖，并在缺少 .env 时从示例复制"
	@echo "  make dev-server   启动 Go 服务（:8088，自动迁移）"
	@echo "  make dev-web      启动 Vite 开发服务器（:5173，代理到 :8088）"
	@echo "  make build        构建前端并嵌入 Go 二进制（bin/wenmo-arena）"
	@echo "  make build-linux-amd64  构建 x86_64 Linux 静态二进制"
	@echo "  make test         Go 单元测试 + 前端类型检查"
	@echo "  make check        类型检查、lint、Go vet 与测试"
	@echo "  make loadtest     运行混合 API / WebSocket 压测（LOADTEST_ARGS 传参数）"
	@echo "  make clean        清理构建产物"

setup:
	@test -f .env || (cp .env.example .env && echo "已生成 .env，请填写数据库与 JWT 配置")
	cd web && npm install

dev-server:
	go run ./cmd/server

dev-web:
	cd web && npm run dev

build-web:
	cd web && npm ci && npm run build
	rm -rf internal/webui/dist
	mkdir -p internal/webui/dist
	cp -r web/dist/. internal/webui/dist/

build-server:
	mkdir -p bin
	CGO_ENABLED=0 go build -trimpath -ldflags="-s -w -X main.version=$(VERSION) $(GIT_BUILD_LDFLAGS)" -o $(BINARY) ./cmd/server

build: build-web build-server
	@echo "构建完成：$(BINARY)（前端已嵌入二进制）"

build-linux-amd64: build-web
	mkdir -p bin
	GOOS=linux GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags="-s -w -X main.version=$(VERSION) $(GIT_BUILD_LDFLAGS)" -o bin/wenmo-arena-linux-amd64 ./cmd/server
	@echo "构建完成：bin/wenmo-arena-linux-amd64"

test:
	go test ./...
	cd web && npm run type-check

lint:
	cd web && npm run lint

fmt:
	gofmt -w cmd internal migrations
	cd web && npm run format

vet:
	go vet ./...

check: vet test lint

loadtest:
	go run ./cmd/loadtest $(LOADTEST_ARGS)

docker-build:
	docker compose build --build-arg VERSION=$(VERSION) --build-arg BUILD_COMMIT=$(BUILD_COMMIT) --build-arg BUILD_COMMIT_SHORT=$(BUILD_COMMIT_SHORT) --build-arg BUILD_COMMIT_DATE=$(BUILD_COMMIT_DATE) --build-arg BUILD_RELEASES_B64=$(BUILD_RELEASES_B64)

docker-up:
	$(MAKE) docker-build
	docker compose up -d --no-build

docker-down:
	docker compose down

clean:
	rm -rf bin web/dist
