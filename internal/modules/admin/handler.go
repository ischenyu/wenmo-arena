// Package admin contains the back-office API. It is isolated from public
// modules and only mounted behind authentication plus the admin guard.
package admin

import (
	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	group := api.Group("/admin", h.deps.RequireAuth(), h.deps.RequireAdmin())
	group.GET("/stats", h.stats)
	group.GET("/announcements", h.listAnnouncements)
	group.POST("/announcements", h.createAnnouncement)
	group.PATCH("/announcements/:id", h.updateAnnouncement)
	group.DELETE("/announcements/:id", h.deleteAnnouncement)
	group.GET("/security-events", h.securityEvents)
	group.GET("/works", h.listWorks)
	group.POST("/works", h.createWork)
	group.PUT("/works/:id", h.updateWork)
	group.DELETE("/works/:id", h.deleteWork)
	group.GET("/questions", h.listQuestions)
	group.POST("/questions", h.createQuestion)
	group.PUT("/questions/:id", h.updateQuestion)
	group.DELETE("/questions/:id", h.deleteQuestion)
	group.GET("/users", h.listUsers)
	group.PATCH("/users/:id", h.updateUser)
	group.GET("/analytics/overview", h.analyticsOverview)
	group.GET("/analytics/players", h.analyticsPlayers)
	group.GET("/analytics/players/:id", h.analyticsPlayer)
	group.GET("/risk/suspects", h.riskSuspects)
	group.POST("/risk/scan", h.riskScan)
	group.GET("/client-logs", h.clientLogs)
	group.GET("/client-logs/:id", h.clientLog)
	group.DELETE("/client-logs/:id", h.deleteClientLog)
}
