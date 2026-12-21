package store

import (
	"context"
	"encoding/json"
	"fmt"
	"strconv"
	"time"

	"github.com/google/uuid"
	"gorm.io/gorm"

	"wenmo-arena/internal/models"
)

func (s *Store) CreatePractice(ctx context.Context, userID int64, questionIDs []int64, mode string, durationSeconds int, endsAt *time.Time, config map[string]any) (models.PracticeSession, error) {
	id := uuid.NewString()
	if mode == "" {
		mode = "standard"
	}
	configRaw, err := json.Marshal(config)
	if err != nil {
		return models.PracticeSession{}, err
	}
	_, err = s.exec(ctx, `INSERT INTO practice_sessions
		(id, user_id, question_ids, answers, mode, duration_seconds, ends_at, config, question_started_at)
		VALUES($1,$2,$3,'{}'::jsonb,$4,$5,$6,$7,now())`, id, userID, questionIDs, mode, durationSeconds, endsAt, string(configRaw))
	if err != nil {
		return models.PracticeSession{}, err
	}
	return models.PracticeSession{
		ID: id, UserID: userID, QuestionIDs: questionIDs,
		Answers: map[string]models.PracticeAnswer{}, StartedAt: time.Now(),
		Mode: mode, DurationSeconds: durationSeconds, EndsAt: endsAt, Config: config,
	}, nil
}

func (s *Store) GetPractice(ctx context.Context, id string, userID int64) (models.PracticeSession, error) {
	var p models.PracticeSession
	var raw, configRaw []byte
	var questionIDsRaw string
	var finished *time.Time
	err := s.queryRow(ctx, `SELECT id, user_id, array_to_json(question_ids)::text, answers, score, correct_count, started_at, finished_at,
		mode, duration_seconds, ends_at, config, question_started_at, wrong_count, avg_elapsed_ms, fast_wrong_count, eligible
		FROM practice_sessions WHERE id=$1 AND user_id=$2`, id, userID).
		Scan(&p.ID, &p.UserID, &questionIDsRaw, &raw, &p.Score, &p.CorrectCount, &p.StartedAt, &finished,
			&p.Mode, &p.DurationSeconds, &p.EndsAt, &configRaw, &p.QuestionStartedAt,
			&p.WrongCount, &p.AvgElapsedMS, &p.FastWrongCount, &p.Eligible)
	if err != nil {
		return p, mapErr(err)
	}
	_ = json.Unmarshal([]byte(questionIDsRaw), &p.QuestionIDs)
	p.Answers = map[string]models.PracticeAnswer{}
	_ = json.Unmarshal(raw, &p.Answers)
	if p.Answers == nil {
		p.Answers = map[string]models.PracticeAnswer{}
	}
	if len(configRaw) > 0 {
		_ = json.Unmarshal(configRaw, &p.Config)
	}
	p.FinishedAt = finished
	return p, nil
}

// SavePracticeAnswer atomically appends one answer if the question has not been
// answered yet. The boolean result reports whether the update happened.
func (s *Store) SavePracticeAnswer(ctx context.Context, id string, userID int64, questionKey string, answers map[string]models.PracticeAnswer, score, correct int, finished bool, wrongCount, avgElapsedMS, fastWrongCount int, eligible bool) (bool, error) {
	raw, err := json.Marshal(answers)
	if err != nil {
		return false, err
	}
	tag, err := s.exec(ctx, `UPDATE practice_sessions SET
		answers=$3, score=$4, correct_count=$5, updated_at=now(),
		finished_at=CASE WHEN $6 THEN now() ELSE finished_at END,
		wrong_count=$8, avg_elapsed_ms=$9, fast_wrong_count=$10, eligible=$11,
		question_started_at=now()
		WHERE id=$1 AND user_id=$2 AND NOT jsonb_exists(answers,$7)`,
		id, userID, string(raw), score, correct, finished, questionKey,
		wrongCount, avgElapsedMS, fastWrongCount, eligible)
	if err != nil {
		return false, err
	}
	return tag.RowsAffected() > 0, nil
}

// FinishPracticeStats finalizes a practice session that timed out without a
// new answer, recording the same per-game stats as a normal completion.
func (s *Store) FinishPracticeStats(ctx context.Context, id string, userID int64, wrongCount, avgElapsedMS, fastWrongCount int, eligible bool) error {
	_, err := s.exec(ctx, `UPDATE practice_sessions SET
		finished_at=COALESCE(finished_at,now()), updated_at=now(),
		wrong_count=$3, avg_elapsed_ms=$4, fast_wrong_count=$5, eligible=$6
		WHERE id=$1 AND user_id=$2`, id, userID, wrongCount, avgElapsedMS, fastWrongCount, eligible)
	return err
}

// AppendPracticeQuestion appends the next extreme-mode question atomically.
func (s *Store) AppendPracticeQuestion(ctx context.Context, id string, userID, questionID int64) (bool, error) {
	tag, err := s.exec(ctx, `UPDATE practice_sessions SET
		question_ids=array_append(question_ids,$2), updated_at=now()
		WHERE id=$1 AND user_id=$3 AND NOT ($2 = ANY(question_ids))`, id, questionID, userID)
	if err != nil {
		return false, err
	}
	return tag.RowsAffected() > 0, nil
}

func (s *Store) FinishPractice(ctx context.Context, id string, userID int64) error {
	_, err := s.exec(ctx, `UPDATE practice_sessions SET finished_at=COALESCE(finished_at,now()), updated_at=now()
		WHERE id=$1 AND user_id=$2`, id, userID)
	return err
}

func (s *Store) CreateFaceMatch(ctx context.Context, hostID, guestID int64, guestToken string, questionIDs, assignments []int64, mode string, durationSeconds int, endsAt *time.Time, config map[string]any) (models.FaceMatch, error) {
	id := uuid.NewString()
	if mode == "" {
		mode = "standard"
	}
	assignmentJSON, err := json.Marshal(assignments)
	if err != nil {
		return models.FaceMatch{}, err
	}
	configRaw, err := json.Marshal(config)
	if err != nil {
		return models.FaceMatch{}, err
	}
	_, err = s.exec(ctx, `INSERT INTO face_matches
		(id, host_user_id, guest_user_id, guest_token, question_ids, assignments, answers,
		 host_question_started_at, guest_question_started_at, mode, duration_seconds, ends_at, config)
		VALUES($1,$2,$3,$4,$5,$6,'[]'::jsonb,now(),now(),$7,$8,$9,$10)`,
		id, hostID, guestID, guestToken, questionIDs, string(assignmentJSON), mode, durationSeconds, endsAt, string(configRaw))
	if err != nil {
		return models.FaceMatch{}, err
	}
	return models.FaceMatch{
		ID: id, HostUserID: hostID, GuestUserID: guestID, GuestToken: guestToken,
		QuestionIDs: questionIDs, Assignments: assignments, Answers: []models.FaceAnswer{},
		CurrentIndex: 0, Status: "playing", StartedAt: time.Now(),
		Mode: mode, DurationSeconds: durationSeconds, EndsAt: endsAt, Config: config,
	}, nil
}

func (s *Store) GetFaceMatch(ctx context.Context, id string, hostID int64) (models.FaceMatch, error) {
	var m models.FaceMatch
	var assignmentsRaw, answersRaw, configRaw []byte
	var questionIDsRaw string
	var finished *time.Time
	err := s.queryRow(ctx, `SELECT id, host_user_id, guest_user_id, guest_token,
		array_to_json(question_ids)::text, assignments, answers, host_score, guest_score, host_correct, guest_correct,
		current_index, status, started_at, finished_at, host_question_started_at, guest_question_started_at,
		mode, duration_seconds, ends_at, config
		FROM face_matches WHERE id=$1 AND host_user_id=$2`, id, hostID).
		Scan(&m.ID, &m.HostUserID, &m.GuestUserID, &m.GuestToken, &questionIDsRaw,
			&assignmentsRaw, &answersRaw, &m.HostScore, &m.GuestScore, &m.HostCorrect, &m.GuestCorrect,
			&m.CurrentIndex, &m.Status, &m.StartedAt, &finished, &m.HostQuestionStartedAt, &m.GuestQuestionStartedAt,
			&m.Mode, &m.DurationSeconds, &m.EndsAt, &configRaw)
	if err != nil {
		return m, mapErr(err)
	}
	_ = json.Unmarshal([]byte(questionIDsRaw), &m.QuestionIDs)
	if len(configRaw) > 0 {
		_ = json.Unmarshal(configRaw, &m.Config)
	}
	if err := json.Unmarshal(assignmentsRaw, &m.Assignments); err != nil {
		return m, fmt.Errorf("decode assignments: %w", err)
	}
	if err := json.Unmarshal(answersRaw, &m.Answers); err != nil {
		return m, fmt.Errorf("decode face answers: %w", err)
	}
	if m.Answers == nil {
		m.Answers = []models.FaceAnswer{}
	}
	m.FinishedAt = finished
	return m, nil
}

// MutateFaceMatch locks one face match, lets the caller validate/mutate it, then
// writes the complete state back. It makes simultaneous left/right answers safe.
func (s *Store) MutateFaceMatch(ctx context.Context, id string, hostID int64, mutate func(*gorm.DB, *models.FaceMatch) error) (models.FaceMatch, error) {
	tx := s.DB.WithContext(ctx).Begin()
	if tx.Error != nil {
		return models.FaceMatch{}, tx.Error
	}
	defer func() { _ = tx.Rollback() }()

	var m models.FaceMatch
	var assignmentsRaw, answersRaw, configRaw []byte
	var questionIDsRaw string
	var finished *time.Time
	err := tx.Raw(`SELECT id, host_user_id, guest_user_id, guest_token,
		array_to_json(question_ids)::text, assignments, answers, host_score, guest_score, host_correct, guest_correct,
		current_index, status, started_at, finished_at, host_question_started_at, guest_question_started_at,
		mode, duration_seconds, ends_at, config
		FROM face_matches WHERE id=$1 AND host_user_id=$2 FOR UPDATE`, id, hostID).
		Row().Scan(&m.ID, &m.HostUserID, &m.GuestUserID, &m.GuestToken, &questionIDsRaw,
		&assignmentsRaw, &answersRaw, &m.HostScore, &m.GuestScore, &m.HostCorrect, &m.GuestCorrect,
		&m.CurrentIndex, &m.Status, &m.StartedAt, &finished, &m.HostQuestionStartedAt, &m.GuestQuestionStartedAt,
		&m.Mode, &m.DurationSeconds, &m.EndsAt, &configRaw)
	if err != nil {
		return m, mapErr(err)
	}
	_ = json.Unmarshal([]byte(questionIDsRaw), &m.QuestionIDs)
	if len(configRaw) > 0 {
		_ = json.Unmarshal(configRaw, &m.Config)
	}
	if err := json.Unmarshal(assignmentsRaw, &m.Assignments); err != nil {
		return m, fmt.Errorf("decode assignments: %w", err)
	}
	if err := json.Unmarshal(answersRaw, &m.Answers); err != nil {
		return m, fmt.Errorf("decode face answers: %w", err)
	}
	m.FinishedAt = finished
	if err := mutate(tx, &m); err != nil {
		return m, err
	}
	if m.Status == "finished" && m.FinishedAt == nil {
		now := time.Now()
		m.FinishedAt = &now
	}
	raw, err := json.Marshal(m.Answers)
	if err != nil {
		return m, err
	}
	assignmentRaw, err := json.Marshal(m.Assignments)
	if err != nil {
		return m, err
	}
	if err := tx.Exec(`UPDATE face_matches SET answers=$2, host_score=$3, guest_score=$4,
		host_correct=$5, guest_correct=$6, status=$7, finished_at=$8,
		host_question_started_at=$9, guest_question_started_at=$10,
		question_ids=$11, assignments=$12, updated_at=now()
		WHERE id=$1`, m.ID, string(raw), m.HostScore, m.GuestScore, m.HostCorrect, m.GuestCorrect, m.Status, m.FinishedAt,
		m.HostQuestionStartedAt, m.GuestQuestionStartedAt, m.QuestionIDs, string(assignmentRaw)).Error; err != nil {
		return m, err
	}
	if err := tx.Commit().Error; err != nil {
		return m, err
	}
	return m, nil
}

// ReadyFaceSide starts the answer timer for one player's current question.
func (s *Store) ReadyFaceSide(ctx context.Context, id string, hostID int64, side string) (bool, error) {
	var tag interface{ RowsAffected() int64 }
	var err error
	if side == "host" {
		tag, err = s.exec(ctx, `UPDATE face_matches SET host_question_started_at=now(), updated_at=now()
			WHERE id=$1 AND host_user_id=$2 AND status='playing'`, id, hostID)
	} else {
		tag, err = s.exec(ctx, `UPDATE face_matches SET guest_question_started_at=now(), updated_at=now()
			WHERE id=$1 AND host_user_id=$2 AND status='playing'`, id, hostID)
	}
	if err != nil {
		return false, err
	}
	return tag.RowsAffected() > 0, nil
}

// SaveFaceAnswer appends an answer to the current question. It only succeeds if
// current_index and the number of answers both match expectedIndex.
func (s *Store) SaveFaceAnswer(ctx context.Context, id string, hostID int64, expectedIndex int, answers []models.FaceAnswer, hostScore, guestScore, hostCorrect, guestCorrect int) (bool, error) {
	raw, err := json.Marshal(answers)
	if err != nil {
		return false, err
	}
	tag, err := s.exec(ctx, `UPDATE face_matches SET
		answers=$3, host_score=$4, guest_score=$5, host_correct=$6, guest_correct=$7, updated_at=now()
		WHERE id=$1 AND host_user_id=$2 AND status='playing'
		AND current_index=$8 AND jsonb_array_length(answers)=$8`,
		id, hostID, string(raw), hostScore, guestScore, hostCorrect, guestCorrect, expectedIndex)
	if err != nil {
		return false, err
	}
	return tag.RowsAffected() > 0, nil
}

func (s *Store) AdvanceFace(ctx context.Context, id string, hostID int64, expectedIndex, nextIndex int, status string) (bool, error) {
	tag, err := s.exec(ctx, `UPDATE face_matches SET
		current_index=$3, status=$4, updated_at=now(),
		finished_at=CASE WHEN $4='finished' THEN now() ELSE finished_at END
		WHERE id=$1 AND host_user_id=$2 AND status='playing'
		AND current_index=$5 AND jsonb_array_length(answers)=$5 + 1`,
		id, hostID, nextIndex, status, expectedIndex)
	if err != nil {
		return false, err
	}
	return tag.RowsAffected() > 0, nil
}

// PracticeAnswersByQuestion returns the answer state for a question.
func PracticeAnswersByQuestion(p models.PracticeSession) map[string]models.PracticeAnswer {
	if p.Answers == nil {
		return map[string]models.PracticeAnswer{}
	}
	return p.Answers
}

// FaceAnswersByQuestion indexes answers by question for convenience.
func FaceAnswersByQuestion(m models.FaceMatch) map[int64]models.FaceAnswer {
	out := make(map[int64]models.FaceAnswer, len(m.Answers))
	for _, a := range m.Answers {
		out[a.QuestionID] = a
	}
	return out
}

func PracticeAnswerKey(id int64) string { return strconv.FormatInt(id, 10) }

func (s *Store) DeletePractice(ctx context.Context, id string) error {
	_, err := s.exec(ctx, `DELETE FROM practice_sessions WHERE id=$1`, id)
	return err
}

// CleanupFaceMatches removes old finished matches that are no longer needed by
// the result page. Guest participants are also removed by CleanupGuests.
func (s *Store) CleanupFaceMatches(ctx context.Context) error {
	_, err := s.exec(ctx, `DELETE FROM face_matches
		WHERE status='finished' AND finished_at < now() - interval '24 hours'`)
	return err
}
