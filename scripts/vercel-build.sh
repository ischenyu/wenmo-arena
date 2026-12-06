#!/usr/bin/env bash
# Vercel 整站构建：Vue 前端 → go:embed → Go 单文件函数。
# 由根目录 vercel.json 调用，避免超过 buildCommand 长度限制。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

export HUSKY=0
export NPM_CONFIG_AUDIT=false
export NPM_CONFIG_FUND=false

echo "==> 安装前端依赖"
cd web
npm ci --include=dev --no-audit --no-fund

echo "==> 构建前端"
npm run build

echo "==> 复制到 go:embed 目录"
cd "$ROOT"
rm -rf internal/webui/dist
mkdir -p internal/webui/dist
cp -r web/dist/. internal/webui/dist/

echo "==> 编译 Go 函数"
CGO_ENABLED=0 go build \
  -buildvcs=false \
  -trimpath \
  -ldflags "-s -w" \
  -o "${VERCEL_OUTPUT_FILE:-server}" \
  ./cmd/server

echo "==> Vercel 构建完成：${VERCEL_OUTPUT_FILE:-server}"
