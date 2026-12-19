# syntax=docker/dockerfile:1

ARG NODE_VERSION=24-alpine
ARG GO_VERSION=1.27-alpine

FROM node:${NODE_VERSION} AS web
WORKDIR /src/web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build-only

FROM golang:${GO_VERSION} AS backend
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY . .
COPY --from=web /src/web/dist ./internal/webui/dist
ARG VERSION=dev
ARG BUILD_COMMIT=unknown
ARG BUILD_COMMIT_SHORT=unknown
ARG BUILD_COMMIT_DATE=
ARG BUILD_RELEASES_B64=
RUN CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w -X main.version=${VERSION} -X wenmo-arena/internal/buildinfo.Commit=${BUILD_COMMIT} -X wenmo-arena/internal/buildinfo.CommitShort=${BUILD_COMMIT_SHORT} -X wenmo-arena/internal/buildinfo.CommitDate=${BUILD_COMMIT_DATE} -X wenmo-arena/internal/buildinfo.ReleasesBase64=${BUILD_RELEASES_B64}" -o /out/wenmo-arena ./cmd/server

FROM alpine:3.21
RUN apk add --no-cache ca-certificates tzdata wget \
    && adduser -D -u 10001 -h /app wenmo
WORKDIR /app
COPY --from=backend /out/wenmo-arena /app/wenmo-arena
RUN mkdir -p /app/data/uploads && chown -R wenmo:wenmo /app/data
ENV APP_ENV=production \
    SERVER_ADDR=:8080 \
    UPLOAD_DIR=/app/data/uploads
USER wenmo
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=4s --start-period=12s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/api/health >/dev/null || exit 1
ENTRYPOINT ["/app/wenmo-arena"]
