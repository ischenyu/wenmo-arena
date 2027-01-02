package admin

import (
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
)

func (h *Handler) clientLogs(c *gin.Context) {
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 20, 1, 100)
	filter := models.ClientErrorLogFilter{
		Page:     page,
		PageSize: size,
		Level:    strings.ToLower(strings.TrimSpace(c.Query("level"))),
		Platform: strings.ToLower(strings.TrimSpace(c.Query("platform"))),
		Search:   strings.TrimSpace(c.Query("search")),
		Days:     httpx.QueryInt(c.Query("days"), 0, 0, 365),
	}
	if len([]rune(filter.Search)) > 100 {
		filter.Search = string([]rune(filter.Search)[:100])
	}
	result, err := h.deps.Store.ListClientErrorLogs(c.Request.Context(), filter)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, result)
}

func (h *Handler) clientLog(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	item, err := h.deps.Store.GetClientErrorLog(c.Request.Context(), id)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"log": item})
}

func (h *Handler) deleteClientLog(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	if err := h.deps.Store.DeleteClientErrorLog(c.Request.Context(), id); err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}
