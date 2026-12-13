package admin

import (
	"net/http"
	"strconv"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

func (h *Handler) listAnnouncements(c *gin.Context) {
	items, err := h.deps.Store.Announcements(c.Request.Context(), false, 50)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

type announcementRequest struct {
	Title   string `json:"title"`
	Content string `json:"content"`
	Active  *bool  `json:"active"`
	Pinned  *bool  `json:"pinned"`
}

func (r announcementRequest) validate(c *gin.Context) (string, string, bool) {
	title := strings.TrimSpace(r.Title)
	content := strings.TrimSpace(r.Content)
	if len([]rune(title)) < 2 || len([]rune(title)) > 80 {
		httpx.Abort(c, http.StatusBadRequest, "公告标题需为 2-80 个字符")
		return "", "", false
	}
	if len([]rune(content)) < 2 || len([]rune(content)) > 2000 {
		httpx.Abort(c, http.StatusBadRequest, "公告内容需为 2-2000 个字符")
		return "", "", false
	}
	return title, content, true
}

func (h *Handler) createAnnouncement(c *gin.Context) {
	var req announcementRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	title, content, ok := req.validate(c)
	if !ok {
		return
	}
	active, pinned := true, false
	if req.Active != nil {
		active = *req.Active
	}
	if req.Pinned != nil {
		pinned = *req.Pinned
	}
	u := httpx.CurrentUser(c)
	item, err := h.deps.Store.CreateAnnouncement(c.Request.Context(), title, content, active, pinned, u.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, gin.H{"announcement": item})
}

func (h *Handler) updateAnnouncement(c *gin.Context) {
	id, err := strconv.ParseInt(c.Param("id"), 10, 64)
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "公告 ID 不正确")
		return
	}
	var req announcementRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	title, content, ok := req.validate(c)
	if !ok {
		return
	}
	active, pinned := true, false
	if req.Active != nil {
		active = *req.Active
	}
	if req.Pinned != nil {
		pinned = *req.Pinned
	}
	item, err := h.deps.Store.UpdateAnnouncement(c.Request.Context(), id, title, content, active, pinned)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"announcement": item})
}

func (h *Handler) deleteAnnouncement(c *gin.Context) {
	id, err := strconv.ParseInt(c.Param("id"), 10, 64)
	if err != nil {
		httpx.Abort(c, http.StatusBadRequest, "公告 ID 不正确")
		return
	}
	if err := h.deps.Store.DeleteAnnouncement(c.Request.Context(), id); err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}

func (h *Handler) securityEvents(c *gin.Context) {
	items, err := h.deps.Store.SecurityEvents(c.Request.Context(), 50)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}
