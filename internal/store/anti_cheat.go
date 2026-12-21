package store

import (
	"context"
	"time"
)

// CountGameStartsSince counts gameplay starts (practice, face-to-face and room
// games) recorded for one user after the given time. Activity events are
// already written by the gameplay/realtime layers, so no extra start table is
// needed for the hourly game cap.
func (s *Store) CountGameStartsSince(ctx context.Context, userID int64, since time.Time) (int, error) {
	var n int
	err := s.queryRow(ctx, `SELECT count(*) FROM activity_events
		WHERE user_id=$1 AND created_at >= $2
		  AND event_type IN ('practice_start','face_start','room_start')`, userID, since).Scan(&n)
	return n, err
}

// GameIsEligible applies the minimum-answered rule used to decide whether a
// game counts for games_played, wins and leaderboard accuracy.
func GameIsEligible(answered, total, minPercent int) bool {
	if total <= 0 || minPercent <= 0 {
		return true
	}
	if minPercent > 100 {
		minPercent = 100
	}
	return answered*100 >= total*minPercent
}
