package account

import (
	"crypto/rand"
	"encoding/hex"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

// uploadBackground accepts a 5 MB local image for the public profile hero.
func (h *Handler) uploadBackground(c *gin.Context) {
	u := httpx.CurrentUser(c)
	if u == nil {
		httpx.Abort(c, http.StatusUnauthorized, "请先登录")
		return
	}
	if u.IsGuest {
		httpx.Abort(c, http.StatusForbidden, "登录后即可上传主页背景")
		return
	}
	file, err := c.FormFile("background")
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "请选择背景图片")
		return
	}
	if file.Size <= 0 || file.Size > 5<<20 {
		httpx.Abort(c, http.StatusBadRequest, "背景图片不能超过 5MB")
		return
	}
	src, err := file.Open()
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "背景图片读取失败")
		return
	}
	defer src.Close()
	head := make([]byte, 512)
	n, _ := io.ReadFull(src, head)
	head = head[:n]
	contentType := http.DetectContentType(head)
	ext := map[string]string{
		"image/jpeg": ".jpg", "image/png": ".png", "image/gif": ".gif", "image/webp": ".webp",
	}[contentType]
	if ext == "" {
		httpx.Abort(c, http.StatusBadRequest, "仅支持 JPG / PNG / GIF / WebP 图片")
		return
	}
	if _, err := src.Seek(0, io.SeekStart); err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "背景图片读取失败")
		return
	}
	random := make([]byte, 8)
	_, _ = rand.Read(random)
	name := fmt.Sprintf("%d_%s%s", u.ID, hex.EncodeToString(random), ext)
	dir := filepath.Join(h.deps.Config.UploadDir, "backgrounds")
	if err := os.MkdirAll(dir, 0o755); err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "背景目录不可用")
		return
	}
	dst, err := os.Create(filepath.Join(dir, name))
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "背景保存失败")
		return
	}
	if _, err := io.Copy(dst, src); err != nil {
		_ = dst.Close()
		httpx.Abort(c, http.StatusInternalServerError, "背景保存失败")
		return
	}
	_ = dst.Close()
	background := "/uploads/backgrounds/" + name
	if strings.HasPrefix(u.Background, "/uploads/backgrounds/") {
		_ = os.Remove(filepath.Join(h.deps.Config.UploadDir, "backgrounds", filepath.Base(u.Background)))
	}
	updated, err := h.deps.Store.UpdateBackground(c.Request.Context(), u.ID, background)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	h.deps.RememberUserIP(c, &updated)
	c.JSON(http.StatusOK, gin.H{"user": updated, "background": background})
}

func (h *Handler) deleteBackground(c *gin.Context) {
	u := httpx.CurrentUser(c)
	if u == nil {
		httpx.Abort(c, http.StatusUnauthorized, "请先登录")
		return
	}
	if strings.HasPrefix(u.Background, "/uploads/backgrounds/") {
		_ = os.Remove(filepath.Join(h.deps.Config.UploadDir, "backgrounds", filepath.Base(u.Background)))
	}
	updated, err := h.deps.Store.UpdateBackground(c.Request.Context(), u.ID, "")
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"user": updated})
}
