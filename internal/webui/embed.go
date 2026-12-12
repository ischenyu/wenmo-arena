// Package webui embeds the production frontend build so the server ships as a
// single self-contained binary. Refresh the embedded copy with `make build` or
// `go generate ./internal/webui`.
//
//go:generate sh -c "cd ../../web && npm run build && rm -rf ../internal/webui/dist && mkdir -p ../internal/webui/dist && cp -r dist/. ../internal/webui/dist/"
package webui

import (
	"crypto/sha256"
	"embed"
	"encoding/hex"
	"io/fs"
)

//go:embed all:dist
var embedded embed.FS

// Dist returns the embedded frontend rooted at its dist directory.
func Dist() (fs.FS, error) {
	return fs.Sub(embedded, "dist")
}

// BuildID 返回前端构建版本标识。index.html 中的资源文件名带内容哈希，
// 因此重新构建前端后该标识会变化，可用于让已打开的旧页面自动刷新。
func BuildID(fsys fs.FS) string {
	if fsys == nil {
		return ""
	}
	data, err := fs.ReadFile(fsys, "index.html")
	if err != nil {
		return ""
	}
	sum := sha256.Sum256(data)
	return hex.EncodeToString(sum[:8])
}
