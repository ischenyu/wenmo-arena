// Package webui embeds the production frontend build so the server ships as a
// single self-contained binary. Refresh the embedded copy with `make build` or
// `go generate ./internal/webui`.
//
//go:generate sh -c "cd ../../web && npm run build && rm -rf ../internal/webui/dist && mkdir -p ../internal/webui/dist && cp -r dist/. ../internal/webui/dist/"
package webui

import (
	"embed"
	"io/fs"
)

//go:embed all:dist
var embedded embed.FS

// Dist returns the embedded frontend rooted at its dist directory.
func Dist() (fs.FS, error) {
	return fs.Sub(embedded, "dist")
}
