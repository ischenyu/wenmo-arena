package admin

import (
	"net/http"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

func (h *Handler) listUsers(c *gin.Context) {
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 20, 1, 100)
	items, err := h.deps.Store.ListUsers(c.Request.Context(), c.Query("search"), page, size)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	for i := range items.Items {
		if h.deps.Geo != nil {
			items.Items[i].IPLocation = h.deps.Geo.Lookup(items.Items[i].LastIP)
		}
	}
	c.JSON(http.StatusOK, items)
}

func (h *Handler) updateUser(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	me := httpx.CurrentUser(c)
	if id == me.ID {
		httpx.Abort(c, http.StatusBadRequest, "不能修改自己的角色或状态")
		return
	}
	var req struct {
		Role   string `json:"role"`
		Status string `json:"status"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if req.Role != "" && req.Role != "player" && req.Role != "admin" {
		httpx.Abort(c, http.StatusBadRequest, "角色只能是 player 或 admin")
		return
	}
	if req.Status != "" && req.Status != "active" && req.Status != "disabled" {
		httpx.Abort(c, http.StatusBadRequest, "状态只能是 active 或 disabled")
		return
	}
	u, err := h.deps.Store.AdminUpdateUser(c.Request.Context(), id, req.Role, req.Status)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, u)
}

func (h *Handler) stats(c *gin.Context) {
	st, err := h.deps.Store.AdminStats(c.Request.Context())
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, st)
}
