package gameplay

import (
	"context"
	"net/http"
	"time"

	"wenmo-arena/internal/models"
)

// checkGameHourLimit enforces the per-user hourly game-start cap. Load-test
// exempt IP/accounts are allowed to generate more games.
func (s *Service) checkGameHourLimit(ctx context.Context, u *models.User, ip string) error {
	if s.Cfg == nil || s.Cfg.IsLoadTestExemptIP(ip) || s.Cfg.IsLoadTestExemptAccount(u.ID, u.Username) {
		return nil
	}
	limit := s.Cfg.GameHourlyLimit
	if limit <= 0 {
		return nil
	}
	count, err := s.Store.CountGameStartsSince(ctx, u.ID, time.Now().Add(-time.Hour))
	if err != nil {
		return err
	}
	if count >= limit {
		return fail(http.StatusTooManyRequests, "本小时对局次数已达上限，请稍后再试")
	}
	return nil
}
