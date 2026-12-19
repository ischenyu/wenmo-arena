// Package account owns identity, sessions, email verification and the
// authenticated user's profile.
package account

import (
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	auth := api.Group("/auth")
	auth.POST("/register", h.deps.RateLimit("register", 10, time.Hour), h.register)
	auth.POST("/login", h.deps.RateLimit("login", 30, 10*time.Minute), h.login)
	auth.POST("/guest", h.deps.RateLimit("guest", 60, 10*time.Minute), h.guest)
	auth.PATCH("/email", h.deps.RequireAuth(), h.bindEmail)
	auth.POST("/email/resend", h.deps.RequireAuth(), h.resendEmailVerification)
	auth.POST("/verify-email", h.deps.RateLimit("verify-email", 30, time.Hour), h.verifyEmail)
	auth.POST("/forgot-password", h.deps.RateLimit("forgot", 10, time.Hour), h.forgotPassword)
	auth.POST("/reset-password", h.deps.RateLimit("reset", 20, time.Hour), h.resetPassword)
	auth.POST("/avatar", h.deps.RequireAuth(), h.uploadAvatar)
	auth.POST("/background", h.deps.RequireAuth(), h.uploadBackground)
	auth.DELETE("/background", h.deps.RequireAuth(), h.deleteBackground)
	auth.GET("/me", h.deps.RequireAuth(), h.me)
	auth.POST("/logout", h.deps.RequireAuth(), h.logout)
	auth.POST("/ws-ticket", h.deps.RequireAuth(), h.wsTicket)
	auth.GET("/voice-ice", h.deps.RequireAuth(), h.voiceICE)
	auth.PATCH("/profile", h.deps.RequireAuth(), h.updateProfile)
	auth.GET("/history", h.deps.RequireAuth(), h.history)

	api.GET("/users/:id", h.publicUser)
}
