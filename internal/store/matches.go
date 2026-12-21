package store

import (
	"context"
	"encoding/json"
	"time"
)

type MatchPlayerResult struct {
	UserID         int64
	Score          int
	CorrectCount   int
	WrongCount     int
	AvgElapsedMS   int
	FastWrongCount int
	Eligible       bool
	Rank           int
	Won            bool
}

type MatchAnswerRecord struct {
	UserID     int64
	QuestionID int64
	Answer     string
	Correct    bool
	ElapsedMS  int
	Points     int
}

type MatchRecord struct {
	ID                 string
	RoomCode           string
	HostUserID         int64
	QuestionCount      int
	SecondsPerQuestion int
	Config             any
	StartedAt          time.Time
	EndedAt            time.Time
	Players            []MatchPlayerResult
	Answers            []MatchAnswerRecord
}

// RecordMatch 持久化整局比赛、每位玩家成绩与逐题作答，并更新用户累计数据。
func (s *Store) RecordMatch(ctx context.Context, m MatchRecord) error {
	configJSON := "{}"
	if m.Config != nil {
		if b, err := json.Marshal(m.Config); err == nil {
			configJSON = string(b)
		}
	}
	tx := s.DB.WithContext(ctx).Begin()
	if tx.Error != nil {
		return tx.Error
	}
	defer func() { _ = tx.Rollback() }()

	if err := tx.Exec(`INSERT INTO matches
		(id, room_code, host_user_id, question_count, seconds_per_question, config, started_at, ended_at)
		VALUES($1,$2,$3,$4,$5,$6,$7,$8)`,
		m.ID, m.RoomCode, m.HostUserID, m.QuestionCount, m.SecondsPerQuestion, configJSON, m.StartedAt, m.EndedAt).Error; err != nil {
		return err
	}
	for _, p := range m.Players {
		if err := tx.Exec(`INSERT INTO match_players
			(match_id, user_id, score, correct_count, wrong_count, avg_elapsed_ms, fast_wrong_count, eligible, rank)
			VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9)`,
			m.ID, p.UserID, p.Score, p.CorrectCount, p.WrongCount, p.AvgElapsedMS,
			p.FastWrongCount, p.Eligible, p.Rank).Error; err != nil {
			return err
		}
		games, wins := 0, 0
		if p.Eligible {
			games = 1
			if p.Won {
				wins = 1
			}
		}
		if err := tx.Exec(`UPDATE users SET
			total_score=total_score+$2, games_played=games_played+$3, wins=wins+$4
			WHERE id=$1`, p.UserID, p.Score, games, wins).Error; err != nil {
			return err
		}
	}
	for _, a := range m.Answers {
		if err := tx.Exec(`INSERT INTO match_answers
			(match_id, user_id, question_id, answer, is_correct, elapsed_ms, points)
			VALUES($1,$2,$3,$4,$5,$6,$7)
			ON CONFLICT (match_id, user_id, question_id) DO NOTHING`,
			m.ID, a.UserID, a.QuestionID, a.Answer, a.Correct, a.ElapsedMS, a.Points).Error; err != nil {
			return err
		}
	}
	return tx.Commit().Error
}
