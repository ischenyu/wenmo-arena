package httpapi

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
)

func (a *API) uploadAvatar(c *gin.Context) {
	u := currentUser(c)
	if u == nil {
		abort(c, http.StatusUnauthorized, "请先登录")
		return
	}
	file, err := c.FormFile("avatar")
	if err != nil {
		abort(c, http.StatusBadRequest, "请选择头像图片")
		return
	}
	if file.Size <= 0 || file.Size > 2<<20 {
		abort(c, http.StatusBadRequest, "头像不能超过 2MB")
		return
	}
	src, err := file.Open()
	if err != nil {
		abort(c, http.StatusBadRequest, "头像读取失败")
		return
	}
	defer src.Close()
	head := make([]byte, 512)
	n, _ := io.ReadFull(src, head)
	head = head[:n]
	contentType := http.DetectContentType(head)
	ext := map[string]string{
		"image/jpeg": ".jpg",
		"image/png":  ".png",
		"image/gif":  ".gif",
		"image/webp": ".webp",
	}[contentType]
	if ext == "" {
		abort(c, http.StatusBadRequest, "仅支持 JPG / PNG / GIF / WebP 图片")
		return
	}
	if _, err := src.Seek(0, io.SeekStart); err != nil {
		abort(c, http.StatusInternalServerError, "头像读取失败")
		return
	}
	random := make([]byte, 8)
	_, _ = rand.Read(random)
	name := fmt.Sprintf("%d_%s%s", u.ID, hex.EncodeToString(random), ext)
	dir := filepath.Join(a.cfg.UploadDir, "avatars")
	if err := os.MkdirAll(dir, 0o755); err != nil {
		abort(c, http.StatusInternalServerError, "头像目录不可用")
		return
	}
	dst, err := os.Create(filepath.Join(dir, name))
	if err != nil {
		abort(c, http.StatusInternalServerError, "头像保存失败")
		return
	}
	if _, err := io.Copy(dst, src); err != nil {
		_ = dst.Close()
		abort(c, http.StatusInternalServerError, "头像保存失败")
		return
	}
	_ = dst.Close()
	avatar := "/uploads/avatars/" + name
	// 清理本账号旧的上传头像，避免目录膨胀。
	if strings.HasPrefix(u.Avatar, "/uploads/avatars/") {
		old := filepath.Join(a.cfg.UploadDir, "avatars", filepath.Base(u.Avatar))
		_ = os.Remove(old)
	}
	updated, err := a.store.UpdateAvatar(c.Request.Context(), u.ID, avatar)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	a.rememberUserIP(c, &updated)
	c.JSON(http.StatusOK, gin.H{"user": updated, "avatar": avatar})
}
