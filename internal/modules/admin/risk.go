package admin

import (
	"net/http"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

func (h *Handler) riskSuspects(c *gin.Context) {
	limit := httpx.QueryInt(c.Query("limit"), 100, 1, 200)
	items, err := h.deps.Store.ListRiskSuspects(c.Request.Context(), limit)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items, "total": len(items)})
}

func (h *Handler) riskScan(c *gin.Context) {
	result, err := h.deps.Store.ScanSuspectRandomGuessers(c.Request.Context())
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, result)
}
