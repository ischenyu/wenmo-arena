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

func (h *Handler) uploadAvatar(c *gin.Context) {
	u := httpx.CurrentUser(c)
	if u == nil {
		httpx.Abort(c, http.StatusUnauthorized, "请先登录")
		return
	}
	file, err := c.FormFile("avatar")
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "请选择头像图片")
		return
	}
	if file.Size <= 0 || file.Size > 2<<20 {
		httpx.Abort(c, http.StatusBadRequest, "头像不能超过 2MB")
		return
	}
	src, err := file.Open()
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "头像读取失败")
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
		httpx.Abort(c, http.StatusInternalServerError, "头像读取失败")
		return
	}
	random := make([]byte, 8)
	_, _ = rand.Read(random)
	name := fmt.Sprintf("%d_%s%s", u.ID, hex.EncodeToString(random), ext)
	dir := filepath.Join(h.deps.Config.UploadDir, "avatars")
	if err := os.MkdirAll(dir, 0o755); err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "头像目录不可用")
		return
	}
	dst, err := os.Create(filepath.Join(dir, name))
	if err != nil {
		httpx.Abort(c, http.StatusInternalServerError, "头像保存失败")
		return
	}
	if _, err := io.Copy(dst, src); err != nil {
		_ = dst.Close()
		httpx.Abort(c, http.StatusInternalServerError, "头像保存失败")
		return
	}
	_ = dst.Close()
	avatar := "/uploads/avatars/" + name
	// Remove this account's previous uploaded avatar to bound disk usage.
	if strings.HasPrefix(u.Avatar, "/uploads/avatars/") {
		old := filepath.Join(h.deps.Config.UploadDir, "avatars", filepath.Base(u.Avatar))
		_ = os.Remove(old)
	}
	updated, err := h.deps.Store.UpdateAvatar(c.Request.Context(), u.ID, avatar)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	h.deps.RememberUserIP(c, &updated)
	c.JSON(http.StatusOK, gin.H{"user": updated, "avatar": avatar})
}
