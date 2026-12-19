package admin

import (
	"net/http"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

func (h *Handler) analyticsOverview(c *gin.Context) {
	data, err := h.deps.Store.ActivityOverview(c.Request.Context())
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}

func (h *Handler) analyticsPlayers(c *gin.Context) {
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 20, 1, 100)
	data, err := h.deps.Store.ActivityPlayers(c.Request.Context(), c.Query("search"), page, size)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}

func (h *Handler) analyticsPlayer(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	limit := httpx.QueryInt(c.Query("limit"), 100, 1, 500)
	data, err := h.deps.Store.PlayerActivity(c.Request.Context(), id, limit)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, data)
}
