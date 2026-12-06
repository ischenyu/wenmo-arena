package store

import (
	"context"
	"encoding/json"
	"time"
)

type MatchPlayerResult struct {
	UserID       int64
	Score        int
	CorrectCount int
	Rank         int
	Won          bool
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
	configJSON := []byte("{}")
	if m.Config != nil {
		if b, err := json.Marshal(m.Config); err == nil {
			configJSON = b
		}
	}
	tx, err := s.Pool.Begin(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback(ctx) }()

	if _, err := tx.Exec(ctx, `INSERT INTO matches
		(id, room_code, host_user_id, question_count, seconds_per_question, config, started_at, ended_at)
		VALUES($1,$2,$3,$4,$5,$6,$7,$8)`,
		m.ID, m.RoomCode, m.HostUserID, m.QuestionCount, m.SecondsPerQuestion, configJSON, m.StartedAt, m.EndedAt); err != nil {
		return err
	}
	for _, p := range m.Players {
		if _, err := tx.Exec(ctx, `INSERT INTO match_players(match_id, user_id, score, correct_count, rank)
			VALUES($1,$2,$3,$4,$5)`, m.ID, p.UserID, p.Score, p.CorrectCount, p.Rank); err != nil {
			return err
		}
		wins := 0
		if p.Won {
			wins = 1
		}
		if _, err := tx.Exec(ctx, `UPDATE users SET
			total_score=total_score+$2, games_played=games_played+1, wins=wins+$3
			WHERE id=$1`, p.UserID, p.Score, wins); err != nil {
			return err
		}
	}
	for _, a := range m.Answers {
		if _, err := tx.Exec(ctx, `INSERT INTO match_answers
			(match_id, user_id, question_id, answer, is_correct, elapsed_ms, points)
			VALUES($1,$2,$3,$4,$5,$6,$7)
			ON CONFLICT (match_id, user_id, question_id) DO NOTHING`,
			m.ID, a.UserID, a.QuestionID, a.Answer, a.Correct, a.ElapsedMS, a.Points); err != nil {
			return err
		}
	}
	return tx.Commit(ctx)
}
