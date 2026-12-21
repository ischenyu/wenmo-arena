package gameplay

import (
	"context"
	"net/http"
	"time"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/modes"
	"wenmo-arena/internal/quiz"
	"wenmo-arena/internal/store"
)

// StartPractice creates either a fixed-round practice or a timed extreme run.
func (s *Service) StartPractice(ctx context.Context, u *models.User, req ModeRequest, ip string) (map[string]any, error) {
	mode, minutes, err := req.normalized()
	if err != nil {
		return nil, err
	}
	limit := req.Rounds
	if mode == ModeExtreme {
		limit = 1
	} else {
		if limit <= 0 {
			limit = 10
		}
		if limit > 30 {
			limit = 30
		}
	}
	questions, err := s.Store.PickQuestions(ctx, req.Filter(limit))
	if err != nil {
		return nil, err
	}
	if len(questions) == 0 {
		return nil, fail(http.StatusBadRequest, "这个范围里暂时没有题目，换个条件试试")
	}
	ids := make([]int64, 0, len(questions))
	for _, q := range questions {
		ids = append(ids, q.ID)
	}
	var endsAt *time.Time
	duration := 0
	if mode == ModeExtreme {
		now := time.Now()
		duration = minutes * 60
		endsAt = endsAtFrom(now, minutes)
	}
	if err := s.checkGameHourLimit(ctx, u, ip); err != nil {
		return nil, err
	}
	session, err := s.Store.CreatePractice(ctx, u.ID, ids, mode, duration, endsAt, filterConfig(req.FilterRequest))
	if err != nil {
		return nil, err
	}
	s.recordSession(ctx, ip, u, mode, "practice_start", "")
	views := questionViews(questions)
	resp := map[string]any{
		"sessionId": session.ID, "questions": views, "total": len(views),
		"startedAt": session.StartedAt, "mode": mode, "durationSeconds": duration,
		"endsAt": unixms(endsAt), "serverNow": time.Now().UnixMilli(),
	}
	if mode == ModeExtreme {
		resp["question"] = views[0]
	}
	return resp, nil
}

func (s *Service) GetPractice(ctx context.Context, u *models.User, id string, ip string) (map[string]any, error) {
	session, err := s.Store.GetPractice(ctx, id, u.ID)
	if err != nil {
		return nil, err
	}
	if session.Mode == ModeExtreme && session.FinishedAt == nil && session.EndsAt != nil && !time.Now().Before(*session.EndsAt) {
		wrong, avg, fast := s.practiceStats(session, session.Answers)
		eligible := store.GameIsEligible(len(session.Answers), len(session.QuestionIDs), s.Cfg.GameMinAnsweredPercent)
		_ = s.Store.FinishPracticeStats(ctx, session.ID, u.ID, wrong, avg, fast, eligible)
		now := time.Now()
		session.FinishedAt = &now
		s.recordSession(ctx, ip, u, ModeExtreme, "practice_finish", "time_up")
	}
	qs, err := s.Store.QuestionsByIDs(ctx, session.QuestionIDs)
	if err != nil {
		return nil, err
	}
	views := make([]map[string]any, 0, len(session.QuestionIDs))
	for _, qid := range session.QuestionIDs {
		if q, ok := qs[qid]; ok {
			views = append(views, modes.QuestionMap(q))
		}
	}
	answered := make([]models.PracticeAnswer, 0, len(session.Answers))
	for _, answer := range session.Answers {
		answered = append(answered, answer)
	}
	return map[string]any{
		"sessionId": session.ID, "questions": views, "answered": answered,
		"score": session.Score, "correctCount": session.CorrectCount,
		"total": len(views), "finishedAt": session.FinishedAt,
		"mode": session.Mode, "durationSeconds": session.DurationSeconds,
		"endsAt": unixms(session.EndsAt), "serverNow": time.Now().UnixMilli(),
	}, nil
}

func (s *Service) AnswerPractice(ctx context.Context, u *models.User, sessionID string, req struct {
	QuestionID int64  `json:"questionId"`
	Index      *int   `json:"index"`
	Text       string `json:"text"`
}, ip string) (map[string]any, error) {
	session, err := s.Store.GetPractice(ctx, sessionID, u.ID)
	if err != nil {
		return nil, err
	}
	if session.FinishedAt != nil {
		return nil, fail(http.StatusConflict, "这组练习已经完成")
	}
	extreme := session.Mode == ModeExtreme
	if extreme && session.EndsAt != nil && !time.Now().Before(*session.EndsAt) {
		wrong, avg, fast := s.practiceStats(session, session.Answers)
		eligible := store.GameIsEligible(len(session.Answers), len(session.QuestionIDs), s.Cfg.GameMinAnsweredPercent)
		_ = s.Store.FinishPracticeStats(ctx, session.ID, u.ID, wrong, avg, fast, eligible)
		s.recordSession(ctx, ip, u, ModeExtreme, "practice_finish", "time_up")
		return map[string]any{
			"finished": true, "timeUp": true, "mode": ModeExtreme,
			"score": session.Score, "correctCount": session.CorrectCount,
			"correct": false, "points": 0, "answered": len(session.Answers),
			"total": len(session.QuestionIDs), "timeLeftMs": 0,
		}, nil
	}
	key := store.PracticeAnswerKey(req.QuestionID)
	if _, exists := session.Answers[key]; exists {
		return nil, fail(http.StatusConflict, "这道题已经答过了")
	}
	qs, err := s.Store.QuestionsByIDs(ctx, session.QuestionIDs)
	if err != nil {
		return nil, err
	}
	q, ok := qs[req.QuestionID]
	if !ok {
		return nil, fail(http.StatusNotFound, "题目不存在")
	}
	correct, correctIndex, correctText, selectedText, msg := modes.Answer(q, req.Index, req.Text)
	if msg != "" {
		return nil, fail(http.StatusBadRequest, msg)
	}
	durationMS := s.practiceQuestionDurationMS()
	started := session.QuestionStartedAt
	if started == nil {
		started = &session.StartedAt
	}
	elapsed := int(time.Since(*started).Milliseconds())
	if elapsed < 0 {
		elapsed = 0
	}
	if elapsed > durationMS {
		elapsed = durationMS
	}
	points := 0
	if correct {
		points = quiz.BasePoints(q.Difficulty)
	} else {
		points, _, _ = quiz.WrongScore(q.Difficulty, elapsed, durationMS, 1)
	}
	newAnswers := make(map[string]models.PracticeAnswer, len(session.Answers)+1)
	for k, v := range session.Answers {
		newAnswers[k] = v
	}
	newAnswers[key] = models.PracticeAnswer{
		QuestionID: q.ID, Index: req.Index, Text: selectedText, Correct: correct, Points: points, ElapsedMS: elapsed,
	}
	score := session.Score + points
	correctCount := session.CorrectCount
	if correct {
		correctCount++
	}
	finished := !extreme && len(newAnswers) >= len(session.QuestionIDs)
	if extreme && session.EndsAt != nil && !time.Now().Before(*session.EndsAt) {
		finished = true
	}
	wrong, avgElapsed, fastWrong := s.practiceStats(session, newAnswers)
	eligible := store.GameIsEligible(len(newAnswers), len(session.QuestionIDs), s.Cfg.GameMinAnsweredPercent)
	okSaved, err := s.Store.SavePracticeAnswer(ctx, session.ID, u.ID, key, newAnswers, score, correctCount, finished, wrong, avgElapsed, fastWrong, eligible)
	if err != nil {
		return nil, err
	}
	if !okSaved {
		return nil, fail(http.StatusConflict, "这道题已经答过了")
	}
	if !u.IsGuest {
		_ = s.Store.AddUserScore(ctx, u.ID, points)
	}
	subject := filterFromConfig(session.Config).Subject
	mode := session.Mode
	if mode == "" {
		mode = ModeStandard
	}
	s.recordAnswer(ctx, ip, u, q.ID, subject, "practice", correct, points)
	resp := map[string]any{
		"correct": correct, "correctIndex": correctIndex, "correctText": correctText,
		"selectedText": selectedText, "points": points, "score": score,
		"correctCount": correctCount, "answered": len(newAnswers),
		"total": len(session.QuestionIDs), "finished": finished,
		"explanation": q.Explanation, "mode": mode,
		"timeLeftMs": remaining(session.EndsAt), "endsAt": unixms(session.EndsAt),
	}
	if finished {
		s.recordSession(ctx, ip, u, "practice", "practice_finish", "")
		if !extreme && u.IsGuest {
			_ = s.Store.DeletePractice(ctx, session.ID)
		}
		if extreme {
			resp["timeUp"] = session.EndsAt != nil && !time.Now().Before(*session.EndsAt)
		}
		return resp, nil
	}
	if extreme {
		next, err := s.nextPracticeQuestion(ctx, session)
		if err != nil {
			return nil, err
		}
		if next == nil {
			_ = s.Store.FinishPractice(ctx, session.ID, u.ID)
			resp["finished"] = true
			resp["exhausted"] = true
			resp["timeUp"] = false
			return resp, nil
		}
		appended, err := s.Store.AppendPracticeQuestion(ctx, session.ID, u.ID, next.ID)
		if err != nil {
			return nil, err
		}
		if appended {
			resp["nextQuestion"] = modes.QuestionMap(*next)
		}
	}
	return resp, nil
}

func (s *Service) practiceQuestionDurationMS() int {
	seconds := 20
	if s.Cfg != nil && s.Cfg.DefaultSeconds > 0 {
		seconds = s.Cfg.DefaultSeconds
	}
	return seconds * 1000
}

func (s *Service) practiceStats(session models.PracticeSession, answers map[string]models.PracticeAnswer) (wrong, avgElapsed, fastWrong int) {
	total := len(session.QuestionIDs)
	durationMS := s.practiceQuestionDurationMS()
	sumElapsed := 0
	answered := 0
	correct := 0
	for _, ans := range answers {
		answered++
		sumElapsed += ans.ElapsedMS
		if ans.Correct {
			correct++
		} else if ans.ElapsedMS <= quiz.FastThresholdMS(durationMS) {
			fastWrong++
		}
	}
	wrong = total - correct
	if wrong < 0 {
		wrong = 0
	}
	sumElapsed += (total - answered) * durationMS
	if total > 0 {
		avgElapsed = sumElapsed / total
	}
	return
}

func (s *Service) nextPracticeQuestion(ctx context.Context, session models.PracticeSession) (*models.Question, error) {
	f := filterFromConfig(session.Config).Filter(1)
	f.ExcludeIDs = session.QuestionIDs
	qs, err := s.Store.PickQuestions(ctx, f)
	if err != nil || len(qs) == 0 {
		return nil, err
	}
	return &qs[0], nil
}

func remaining(end *time.Time) int64 {
	if end == nil {
		return 0
	}
	ms := time.Until(*end).Milliseconds()
	if ms < 0 {
		return 0
	}
	return ms
}
