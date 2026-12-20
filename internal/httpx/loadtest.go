package httpx

import (
	"github.com/gin-gonic/gin"
)

// IsLoadTestExempt reports whether the current request comes from an explicit
// load-test IP or authenticated load-test account. Exempt requests bypass
// per-IP rate limiting and automatic script bans.
func (d *Deps) IsLoadTestExempt(c *gin.Context) bool {
	if d == nil || d.Config == nil {
		return false
	}
	if d.Config.IsLoadTestExemptIP(c.ClientIP()) {
		return true
	}
	if u := CurrentUser(c); u != nil && d.Config.IsLoadTestExemptAccount(u.ID, u.Username) {
		return true
	}
	if d.Auth != nil {
		if claims, err := d.Auth.ParseAccessToken(TrimBearer(c.GetHeader("Authorization"))); err == nil {
			if d.Config.IsLoadTestExemptAccount(claims.UserID, claims.Username) {
				return true
			}
		}
	}
	return false
}
