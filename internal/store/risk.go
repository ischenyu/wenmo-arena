package store

import (
	"context"
	"time"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/quiz"
)

const (
	RiskWindowGames    = 10
	RiskMinAccuracy    = 0.15
	RiskMaxAccuracy    = 0.35
	RiskFastWrongRatio = 0.60
)

var RiskFastThresholdMS = quiz.FastThresholdMS(quiz.DefaultQuestionMS)

// ScanSuspectRandomGuessers finds accounts whose last RiskWindowGames
// completed games have accuracy near the 4-choice random baseline (0.15-0.35)
// and either a very low average elapsed time or a high fast-wrong ratio.
// Flags are stored in user_risk_flags; no user is disabled.
func (s *Store) ScanSuspectRandomGuessers(ctx context.Context) (models.RiskScanResult, error) {
	tx := s.DB.WithContext(ctx).Begin()
	if tx.Error != nil {
		return models.RiskScanResult{}, tx.Error
	}
	defer func() { _ = tx.Rollback() }()

	rows, err := tx.Raw(`WITH games AS (
			SELECT mp.user_id, mp.correct_count, mp.wrong_count, mp.avg_elapsed_ms, mp.fast_wrong_count,
			       m.ended_at AS ended_at
			FROM match_players mp
			JOIN matches m ON m.id=mp.match_id
			WHERE mp.eligible = TRUE AND mp.avg_elapsed_ms > 0
			UNION ALL
			SELECT p.user_id, p.correct_count, p.wrong_count, p.avg_elapsed_ms, p.fast_wrong_count,
			       p.finished_at AS ended_at
			FROM practice_sessions p
			WHERE p.eligible = TRUE AND p.finished_at IS NOT NULL AND p.avg_elapsed_ms > 0
		), ranked AS (
			SELECT *, row_number() OVER (PARTITION BY user_id ORDER BY ended_at DESC) AS rn
			FROM games
		), agg AS (
			SELECT user_id,
			       count(*) AS games,
			       COALESCE(sum(correct_count),0)::bigint AS correct_count,
			       COALESCE(sum(wrong_count),0)::bigint AS wrong_count,
			       COALESCE(avg(avg_elapsed_ms),0)::int AS avg_elapsed_ms,
			       COALESCE(sum(fast_wrong_count),0)::bigint AS fast_wrong_count
			FROM ranked
			WHERE rn <= $1
			GROUP BY user_id
			HAVING count(*) >= $1
		)
		SELECT u.id, u.username, u.nickname, u.is_guest,
		       a.games, a.correct_count, a.wrong_count,
		       CASE WHEN a.correct_count+a.wrong_count > 0
		            THEN ROUND(100.0 * a.correct_count / (a.correct_count+a.wrong_count))::int
		            ELSE 0 END AS accuracy,
		       a.avg_elapsed_ms, a.fast_wrong_count
		FROM agg a
		JOIN users u ON u.id=a.user_id
		WHERE u.is_guest = FALSE
		  AND a.correct_count+a.wrong_count > 0
		  AND a.correct_count::float / (a.correct_count+a.wrong_count) BETWEEN $2 AND $3
		  AND (
		      a.avg_elapsed_ms < $4
		      OR (a.wrong_count > 0 AND a.fast_wrong_count::float / a.wrong_count > $5)
		  )
		ORDER BY a.correct_count+a.wrong_count DESC, u.id`,
		RiskWindowGames, RiskMinAccuracy, RiskMaxAccuracy, RiskFastThresholdMS, RiskFastWrongRatio).Rows()
	if err != nil {
		return models.RiskScanResult{}, err
	}
	items := make([]models.RiskSuspect, 0)
	ids := make([]int64, 0)
	for rows.Next() {
		var it models.RiskSuspect
		if err := rows.Scan(&it.UserID, &it.Username, &it.Nickname, &it.IsGuest, &it.Games,
			&it.CorrectCount, &it.WrongCount, &it.Accuracy, &it.AvgElapsedMS, &it.FastWrongCount); err != nil {
			rows.Close()
			return models.RiskScanResult{}, err
		}
		it.NetScore = it.CorrectCount - it.WrongCount
		items = append(items, it)
		ids = append(ids, it.UserID)
	}
	if err := rows.Err(); err != nil {
		rows.Close()
		return models.RiskScanResult{}, err
	}
	rows.Close()

	if len(ids) == 0 {
		if err := tx.Exec(`UPDATE user_risk_flags SET suspect_random_guesser=FALSE, marked_at=NULL, updated_at=now()
			WHERE suspect_random_guesser=TRUE`).Error; err != nil {
			return models.RiskScanResult{}, err
		}
	} else {
		if err := tx.Exec(`UPDATE user_risk_flags SET suspect_random_guesser=FALSE, marked_at=NULL, updated_at=now()
			WHERE suspect_random_guesser=TRUE AND NOT (user_id = ANY($1))`, ids).Error; err != nil {
			return models.RiskScanResult{}, err
		}
		for _, it := range items {
			if err := tx.Exec(`INSERT INTO user_risk_flags
				(user_id, suspect_random_guesser, marked_at, games, correct_count, wrong_count, accuracy, avg_elapsed_ms, fast_wrong_count, updated_at)
				VALUES($1, TRUE, now(), $2, $3, $4, $5, $6, $7, now())
				ON CONFLICT (user_id) DO UPDATE SET
					suspect_random_guesser=TRUE,
					marked_at=COALESCE(user_risk_flags.marked_at, now()),
					games=$2, correct_count=$3, wrong_count=$4, accuracy=$5,
					avg_elapsed_ms=$6, fast_wrong_count=$7, updated_at=now()`,
				it.UserID, it.Games, it.CorrectCount, it.WrongCount, it.Accuracy,
				it.AvgElapsedMS, it.FastWrongCount).Error; err != nil {
				return models.RiskScanResult{}, err
			}
		}
	}
	if err := tx.Commit().Error; err != nil {
		return models.RiskScanResult{}, err
	}
	// Attach persisted marked_at values for the returned items.
	markedRows, err := s.query(ctx, `SELECT user_id, marked_at FROM user_risk_flags`)
	if err == nil {
		defer markedRows.Close()
		marks := map[int64]time.Time{}
		for markedRows.Next() {
			var userID int64
			var marked *time.Time
			if err := markedRows.Scan(&userID, &marked); err == nil && marked != nil {
				marks[userID] = *marked
			}
		}
		for i := range items {
			if marked, ok := marks[items[i].UserID]; ok {
				m := marked
				items[i].MarkedAt = &m
			}
		}
	}
	return models.RiskScanResult{Marked: len(items), Items: items}, nil
}

// ListRiskSuspects returns flagged accounts for admin review. It does not
// remove or alter any account status.
func (s *Store) ListRiskSuspects(ctx context.Context, limit int) ([]models.RiskSuspect, error) {
	if limit < 1 || limit > 200 {
		limit = 100
	}
	rows, err := s.query(ctx, `SELECT u.id, u.username, u.nickname, u.is_guest,
		       f.games, f.correct_count, f.wrong_count, f.accuracy, f.avg_elapsed_ms,
		       f.fast_wrong_count, f.marked_at
		FROM user_risk_flags f
		JOIN users u ON u.id=f.user_id
		WHERE f.suspect_random_guesser=TRUE
		ORDER BY f.marked_at DESC NULLS LAST, u.id
		LIMIT $1`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	items := make([]models.RiskSuspect, 0)
	for rows.Next() {
		var it models.RiskSuspect
		if err := rows.Scan(&it.UserID, &it.Username, &it.Nickname, &it.IsGuest,
			&it.Games, &it.CorrectCount, &it.WrongCount, &it.Accuracy,
			&it.AvgElapsedMS, &it.FastWrongCount, &it.MarkedAt); err != nil {
			return nil, err
		}
		it.NetScore = it.CorrectCount - it.WrongCount
		items = append(items, it)
	}
	return items, rows.Err()
}
