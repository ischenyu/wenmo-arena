package gameplay

import (
	"context"
	"net/http"
	"strings"
	"time"

	"gorm.io/gorm"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/modes"
	"wenmo-arena/internal/quiz"
	"wenmo-arena/internal/store"
)

type FaceOnlineRequest struct {
	OpponentUsername string `json:"opponentUsername"`
	OpponentPassword string `json:"opponentPassword"`
	ModeRequest
}

type FaceLocalRequest struct {
	OpponentNickname string `json:"opponentNickname"`
	ModeRequest
}

type FaceAnswerRequest struct {
	GuestToken string `json:"guestToken"`
	QuestionID int64  `json:"questionId"`
	Index      *int   `json:"index"`
	Text       string `json:"text"`
}

func (s *Service) StartFaceOnline(ctx context.Context, host *models.User, req FaceOnlineRequest, ip string) (map[string]any, error) {
	guest, msg := s.validateOpponent(ctx, req.OpponentUsername, req.OpponentPassword, host.ID)
	if msg != "" {
		return nil, fail(http.StatusUnauthorized, msg)
	}
	return s.beginFace(ctx, *host, guest, req.ModeRequest, ip)
}

func (s *Service) StartFaceLocal(ctx context.Context, host *models.User, req FaceLocalRequest, ip string) (map[string]any, error) {
	nickname := strings.TrimSpace(req.OpponentNickname)
	if nickname == "" {
		nickname = "玩家二"
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		return nil, fail(http.StatusBadRequest, "玩家二昵称需为 2-24 个字符")
	}
	hash, err := auth.HashPassword(auth.RandomToken(24))
	if err != nil {
		return nil, fail(http.StatusInternalServerError, "创建玩家二失败")
	}
	var guest models.User
	for i := 0; i < 5; i++ {
		username := "guest_" + auth.RandomToken(6)
		guest, err = s.Store.CreateGuestUser(ctx, username, nickname, hash)
		if err == nil {
			break
		}
		if err != store.ErrConflict {
			return nil, err
		}
	}
	if err != nil {
		return nil, fail(http.StatusInternalServerError, "创建玩家二失败，请重试")
	}
	return s.beginFace(ctx, *host, guest, req.ModeRequest, ip)
}

func (s *Service) validateOpponent(ctx context.Context, username, password string, hostID int64) (models.User, string) {
	opponent, err := s.Store.GetUserByUsername(ctx, auth.NormalizeUsername(username))
	if err != nil || !auth.CheckPassword(opponent.PasswordHash, password) {
		return models.User{}, "对手账号或密码不正确"
	}
	if opponent.Status != "active" {
		return models.User{}, "对手账号已被停用"
	}
	if opponent.ID == hostID {
		return models.User{}, "不能和自己 PK"
	}
	return opponent.User, ""
}

func normalizePerPlayer(v int) int {
	if v < 4 {
		return 6
	}
	if v > 10 {
		return 10
	}
	return v
}

func (s *Service) beginFace(ctx context.Context, host, guest models.User, req ModeRequest, ip string) (map[string]any, error) {
	mode, minutes, err := req.normalized()
	if err != nil {
		return nil, err
	}
	total := normalizePerPlayer(req.Rounds) * 2
	if mode == ModeExtreme {
		total = 2
	}
	questions, err := s.Store.PickQuestions(ctx, req.Filter(total))
	if err != nil {
		return nil, err
	}
	if len(questions) < 2 {
		return nil, fail(http.StatusBadRequest, "题目不够，至少需要 2 道题")
	}
	ids := make([]int64, 0, len(questions))
	assignments := make([]int64, 0, len(questions))
	for i, q := range questions {
		ids = append(ids, q.ID)
		if i%2 == 0 {
			assignments = append(assignments, host.ID)
		} else {
			assignments = append(assignments, guest.ID)
		}
	}
	if err := s.checkGameHourLimit(ctx, &host, ip); err != nil {
		return nil, err
	}
	guestIP := guest.LastIP
	if guestIP == "" {
		guestIP = ip
	}
	if err := s.checkGameHourLimit(ctx, &guest, guestIP); err != nil {
		return nil, err
	}
	token := auth.RandomToken(24)
	var endsAt *time.Time
	duration := 0
	if mode == ModeExtreme {
		now := time.Now()
		duration = minutes * 60
		endsAt = endsAtFrom(now, minutes)
	}
	match, err := s.Store.CreateFaceMatch(ctx, host.ID, guest.ID, token, ids, assignments, mode, duration, endsAt, filterConfig(req.FilterRequest))
	if err != nil {
		return nil, err
	}
	s.recordSession(ctx, ip, &host, mode, "face_start", "")
	s.recordSession(ctx, ip, &guest, mode, "face_start", "")
	state, err := s.faceState(ctx, &match)
	if err != nil {
		return nil, err
	}
	state["guestToken"] = token
	return state, nil
}

func (s *Service) GetFace(ctx context.Context, hostID int64, id string, ip string) (map[string]any, error) {
	m, err := s.Store.GetFaceMatch(ctx, id, hostID)
	if err != nil {
		return nil, err
	}
	m, err = s.expireFace(ctx, m, ip)
	if err != nil {
		return nil, err
	}
	return s.faceState(ctx, &m)
}

func (s *Service) expireFace(ctx context.Context, m models.FaceMatch, ip string) (models.FaceMatch, error) {
	if m.Mode != ModeExtreme || m.Status != "playing" || m.EndsAt == nil || time.Now().Before(*m.EndsAt) {
		return m, nil
	}
	updated, err := s.Store.MutateFaceMatch(ctx, m.ID, m.HostUserID, func(_ *gorm.DB, fm *models.FaceMatch) error {
		fm.Status = "finished"
		return nil
	})
	if err != nil {
		return m, err
	}
	if err := s.persistFace(ctx, &updated); err != nil {
		return updated, err
	}
	host, _ := s.Store.GetUserByID(ctx, updated.HostUserID)
	guest, _ := s.Store.GetUserByID(ctx, updated.GuestUserID)
	s.recordSession(ctx, ip, &host, ModeExtreme, "face_finish", "")
	s.recordSession(ctx, ip, &guest, ModeExtreme, "face_finish", "")
	return updated, nil
}

func (s *Service) ReadyFace(ctx context.Context, hostID int64, id, guestToken, ip string) (map[string]any, error) {
	m, err := s.Store.GetFaceMatch(ctx, id, hostID)
	if err != nil {
		return nil, err
	}
	m, err = s.expireFace(ctx, m, ip)
	if err != nil {
		return nil, err
	}
	if m.Status == "finished" {
		return s.faceState(ctx, &m)
	}
	side := "host"
	playerID := m.HostUserID
	if guestToken != "" {
		if guestToken != m.GuestToken {
			return nil, fail(http.StatusForbidden, "玩家二身份校验失败")
		}
		side = "guest"
		playerID = m.GuestUserID
	}
	if _, ok := faceNextQuestion(&m, playerID); ok {
		if _, err := s.Store.ReadyFaceSide(ctx, m.ID, hostID, side); err != nil {
			return nil, err
		}
		if m, err = s.Store.GetFaceMatch(ctx, m.ID, hostID); err != nil {
			return nil, err
		}
	}
	return s.faceState(ctx, &m)
}

func (s *Service) AnswerFace(ctx context.Context, host *models.User, id string, req FaceAnswerRequest, ip string) (map[string]any, error) {
	playerID := host.ID
	if req.GuestToken != "" {
		playerID = 0
	}
	var reveal map[string]any
	var expired bool
	updated, err := s.Store.MutateFaceMatch(ctx, id, host.ID, func(tx *gorm.DB, m *models.FaceMatch) error {
		if m.Status != "playing" {
			return fail(http.StatusConflict, "这场比赛已经结束")
		}
		if m.Mode == ModeExtreme && m.EndsAt != nil && !time.Now().Before(*m.EndsAt) {
			m.Status = "finished"
			expired = true
			return nil
		}
		if req.GuestToken != "" {
			if req.GuestToken != m.GuestToken {
				return fail(http.StatusForbidden, "玩家二身份校验失败")
			}
			playerID = m.GuestUserID
		}
		nextID, ok := faceNextQuestion(m, playerID)
		if !ok {
			return fail(http.StatusConflict, "你已经答完所有题目")
		}
		if req.QuestionID != nextID {
			return fail(http.StatusConflict, "这道题不是你的当前题目，请刷新")
		}
		q, err := s.Store.GetQuestion(ctx, nextID)
		if err != nil {
			return err
		}
		correct, correctIndex, correctText, selectedText, msg := modes.Answer(q, req.Index, req.Text)
		if msg != "" {
			return fail(http.StatusBadRequest, msg)
		}
		started := m.GuestQuestionStartedAt
		if playerID == m.HostUserID {
			started = m.HostQuestionStartedAt
		}
		elapsed := 20000
		if started != nil {
			elapsed = int(time.Since(*started).Milliseconds())
		}
		if elapsed < 0 {
			elapsed = 0
		}
		if elapsed > 20000 {
			elapsed = 20000
		}
		streak := facePreviousStreak(m, playerID)
		points, speedBonus, streakBonus := 0, 0, 0
		if correct {
			points, speedBonus, streakBonus = quiz.Score(q.Difficulty, elapsed, 20000, streak)
		} else {
			points, _, _ = quiz.WrongScore(q.Difficulty, elapsed, 20000, facePreviousWrongStreak(m, playerID)+1)
		}
		if playerID == m.HostUserID {
			m.HostQuestionStartedAt = nil
		} else {
			m.GuestQuestionStartedAt = nil
		}
		m.Answers = append(m.Answers, models.FaceAnswer{
			QuestionID: q.ID, UserID: playerID, Index: req.Index, Text: selectedText,
			Correct: correct, Points: points, ElapsedMS: elapsed,
		})
		if playerID == m.HostUserID {
			m.HostScore += points
			if correct {
				m.HostCorrect++
			}
		} else {
			m.GuestScore += points
			if correct {
				m.GuestCorrect++
			}
		}
		reveal = map[string]any{
			"correct": correct, "correctIndex": correctIndex, "correctText": correctText,
			"selectedText": selectedText, "points": points, "speedBonus": speedBonus,
			"streakBonus": streakBonus, "elapsedMs": elapsed, "explanation": q.Explanation,
			"userId": playerID,
		}
		if m.Mode == ModeExtreme {
			if m.EndsAt != nil && !time.Now().Before(*m.EndsAt) {
				m.Status = "finished"
				return nil
			}
			next, err := s.nextFaceQuestionTx(ctx, tx, m, playerID)
			if err != nil {
				return err
			}
			if next == nil {
				m.Status = "finished"
				return nil
			}
			m.QuestionIDs = append(m.QuestionIDs, next.ID)
			m.Assignments = append(m.Assignments, playerID)
			now := time.Now()
			if playerID == m.HostUserID {
				m.HostQuestionStartedAt = &now
			} else {
				m.GuestQuestionStartedAt = &now
			}
			return nil
		}
		if len(m.Answers) >= len(m.QuestionIDs) {
			m.Status = "finished"
		}
		return nil
	})
	if err != nil {
		if re, ok := err.(*RequestError); ok {
			return nil, re
		}
		return nil, err
	}
	if updated.Status == "finished" {
		if err := s.persistFace(ctx, &updated); err != nil {
			return nil, err
		}
		s.recordSession(ctx, ip, host, updated.Mode, "face_finish", "")
		if guest, err := s.Store.GetUserByID(ctx, updated.GuestUserID); err == nil {
			s.recordSession(ctx, ip, &guest, updated.Mode, "face_finish", "")
		}
	}
	state, err := s.faceState(ctx, &updated)
	if err != nil {
		return nil, err
	}
	if reveal != nil {
		state["reveal"] = reveal
		state["playerId"] = playerID
		subject := filterFromConfig(updated.Config).Subject
		correct, _ := reveal["correct"].(bool)
		points, _ := reveal["points"].(int)
		actor := host
		if playerID != updated.HostUserID {
			if guest, err := s.Store.GetUserByID(ctx, playerID); err == nil {
				actor = &guest
			}
		}
		s.recordAnswer(ctx, ip, actor, req.QuestionID, subject, "face", correct, points)
	}
	if expired {
		state["timeUp"] = true
	}
	return state, nil
}

func (s *Service) nextFaceQuestionTx(ctx context.Context, tx *gorm.DB, m *models.FaceMatch, playerID int64) (*models.Question, error) {
	f := filterFromConfig(m.Config).Filter(1)
	f.ExcludeIDs = m.QuestionIDs
	qs, err := s.Store.PickQuestionsTx(ctx, tx, f)
	if err != nil || len(qs) == 0 {
		return nil, err
	}
	return &qs[0], nil
}

func (s *Service) faceState(ctx context.Context, m *models.FaceMatch) (map[string]any, error) {
	questions, err := s.Store.QuestionsByIDs(ctx, m.QuestionIDs)
	if err != nil {
		return nil, err
	}
	host, err := s.Store.GetUserByID(ctx, m.HostUserID)
	if err != nil {
		return nil, err
	}
	guest, err := s.Store.GetUserByID(ctx, m.GuestUserID)
	if err != nil {
		return nil, err
	}
	side := func(u models.User, role string, score, correct int) map[string]any {
		out := map[string]any{
			"userId": u.ID, "username": u.Username, "nickname": u.Nickname, "avatar": u.Avatar,
			"isGuest": u.IsGuest, "role": role, "score": score, "correctCount": correct,
			"answeredCount": faceAnsweredCount(m, u.ID), "total": faceTotalAssigned(m, u.ID),
			"finished": false,
		}
		if qid, ok := faceNextQuestion(m, u.ID); ok {
			if q, exists := questions[qid]; exists {
				out["question"] = modes.QuestionMap(q)
			}
		} else {
			out["finished"] = true
		}
		return out
	}
	state := map[string]any{
		"matchId": m.ID, "status": m.Status, "total": len(m.QuestionIDs),
		"host":  side(host, "host", m.HostScore, m.HostCorrect),
		"guest": side(guest, "guest", m.GuestScore, m.GuestCorrect),
		"mode":  m.Mode, "durationSeconds": m.DurationSeconds, "endsAt": unixms(m.EndsAt),
		"serverNow": time.Now().UnixMilli(),
	}
	if m.Status == "finished" {
		state["finished"] = true
		state["standings"] = faceStandings(m, host, guest)
	}
	return state, nil
}

func facePreviousWrongStreak(m *models.FaceMatch, userID int64) int {
	n := 0
	for i := len(m.Answers) - 1; i >= 0; i-- {
		a := m.Answers[i]
		if a.UserID != userID {
			continue
		}
		if a.Correct {
			break
		}
		n++
	}
	return n
}

func facePreviousStreak(m *models.FaceMatch, userID int64) int {
	n := 0
	for i := len(m.Answers) - 1; i >= 0; i-- {
		a := m.Answers[i]
		if a.UserID != userID {
			continue
		}
		if !a.Correct {
			break
		}
		n++
	}
	return n
}

func faceNextQuestion(m *models.FaceMatch, userID int64) (int64, bool) {
	answered := make(map[int64]bool, len(m.Answers))
	for _, ans := range m.Answers {
		answered[ans.QuestionID] = true
	}
	for i, uid := range m.Assignments {
		if uid == userID && !answered[m.QuestionIDs[i]] {
			return m.QuestionIDs[i], true
		}
	}
	return 0, false
}

func faceAnsweredCount(m *models.FaceMatch, userID int64) int {
	n := 0
	for _, ans := range m.Answers {
		if ans.UserID == userID {
			n++
		}
	}
	return n
}

func faceTotalAssigned(m *models.FaceMatch, userID int64) int {
	n := 0
	for _, uid := range m.Assignments {
		if uid == userID {
			n++
		}
	}
	return n
}

func faceStandings(m *models.FaceMatch, host, guest models.User) []map[string]any {
	hostRank, guestRank := 1, 2
	hostWon, guestWon := true, false
	if m.GuestScore > m.HostScore || (m.GuestScore == m.HostScore && m.GuestCorrect > m.HostCorrect) {
		hostRank, guestRank = 2, 1
		hostWon, guestWon = false, true
	} else if m.GuestScore == m.HostScore && m.GuestCorrect == m.HostCorrect {
		hostRank, guestRank = 1, 1
		hostWon, guestWon = true, true
	}
	return []map[string]any{
		{"userId": host.ID, "nickname": host.Nickname, "avatar": host.Avatar, "isGuest": host.IsGuest,
			"role": "host", "score": m.HostScore, "correctCount": m.HostCorrect, "rank": hostRank, "won": hostWon},
		{"userId": guest.ID, "nickname": guest.Nickname, "avatar": guest.Avatar, "isGuest": guest.IsGuest,
			"role": "guest", "score": m.GuestScore, "correctCount": m.GuestCorrect, "rank": guestRank, "won": guestWon},
	}
}

func (s *Service) persistFace(ctx context.Context, m *models.FaceMatch) error {
	host, err := s.Store.GetUserByID(ctx, m.HostUserID)
	if err != nil {
		return err
	}
	guest, err := s.Store.GetUserByID(ctx, m.GuestUserID)
	if err != nil {
		return err
	}
	hostRank, guestRank := 1, 2
	if m.GuestScore > m.HostScore || (m.GuestScore == m.HostScore && m.GuestCorrect > m.HostCorrect) {
		hostRank, guestRank = 2, 1
	}
	hostWon := hostRank == 1
	guestWon := guestRank == 1
	if m.GuestScore == m.HostScore && m.GuestCorrect == m.HostCorrect {
		hostWon, guestWon = true, true
	}
	questionDurationMS := 20000
	thresholdMS := quiz.FastThresholdMS(questionDurationMS)
	hostTotal := faceTotalAssigned(m, host.ID)
	guestTotal := faceTotalAssigned(m, guest.ID)
	hostAnswered := faceAnsweredCount(m, host.ID)
	guestAnswered := faceAnsweredCount(m, guest.ID)

	faceStats := func(userID int64, correct, total, answered int) (wrong, avgElapsed, fastWrong int, eligible bool) {
		wrong = total - correct
		if wrong < 0 {
			wrong = 0
		}
		sumElapsed := 0
		for _, ans := range m.Answers {
			if ans.UserID != userID {
				continue
			}
			sumElapsed += ans.ElapsedMS
			if !ans.Correct && ans.ElapsedMS <= thresholdMS {
				fastWrong++
			}
		}
		sumElapsed += (total - answered) * questionDurationMS
		if total > 0 {
			avgElapsed = sumElapsed / total
		}
		eligible = store.GameIsEligible(answered, total, s.Cfg.GameMinAnsweredPercent)
		return
	}
	hostWrong, hostAvg, hostFastWrong, hostEligible := faceStats(host.ID, m.HostCorrect, hostTotal, hostAnswered)
	guestWrong, guestAvg, guestFastWrong, guestEligible := faceStats(guest.ID, m.GuestCorrect, guestTotal, guestAnswered)

	players := []store.MatchPlayerResult{
		{UserID: host.ID, Score: m.HostScore, CorrectCount: m.HostCorrect, WrongCount: hostWrong,
			AvgElapsedMS: hostAvg, FastWrongCount: hostFastWrong, Eligible: hostEligible, Rank: hostRank, Won: hostWon},
		{UserID: guest.ID, Score: m.GuestScore, CorrectCount: m.GuestCorrect, WrongCount: guestWrong,
			AvgElapsedMS: guestAvg, FastWrongCount: guestFastWrong, Eligible: guestEligible, Rank: guestRank, Won: guestWon},
	}
	answers := make([]store.MatchAnswerRecord, 0, len(m.Answers)+hostTotal+guestTotal)
	answeredKeys := make(map[[2]int64]bool, len(m.Answers))
	for _, ans := range m.Answers {
		answeredKeys[[2]int64{ans.UserID, ans.QuestionID}] = true
		answers = append(answers, store.MatchAnswerRecord{
			UserID: ans.UserID, QuestionID: ans.QuestionID, Answer: ans.Text,
			Correct: ans.Correct, ElapsedMS: ans.ElapsedMS, Points: ans.Points,
		})
	}
	// Record unanswered assigned questions with the server-side question
	// duration, satisfying the timed-out/unanswered audit requirement.
	for i, qid := range m.QuestionIDs {
		if i >= len(m.Assignments) {
			break
		}
		uid := m.Assignments[i]
		if answeredKeys[[2]int64{uid, qid}] {
			continue
		}
		answers = append(answers, store.MatchAnswerRecord{
			UserID: uid, QuestionID: qid, Answer: "",
			Correct: false, ElapsedMS: questionDurationMS, Points: 0,
		})
	}
	record := store.MatchRecord{
		ID: m.ID, RoomCode: "F2F-" + strings.ToUpper(m.ID[:6]), HostUserID: host.ID,
		QuestionCount: hostTotal, SecondsPerQuestion: 0,
		Config: map[string]any{"mode": m.Mode}, StartedAt: m.StartedAt, EndedAt: time.Now(),
		Players: players, Answers: answers,
	}
	return s.Store.RecordMatch(ctx, record)
}
