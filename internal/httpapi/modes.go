package httpapi

import (
	"context"
	"log"
	"net/http"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/quiz"
	"wenmo-arena/internal/store"
)

type modeFilterRequest struct {
	Rounds     int      `json:"rounds"`
	Subject    string   `json:"subject"`
	MaxLevel   int      `json:"maxLevel"`
	WorkIDs    []int64  `json:"workIds"`
	QTypes     []string `json:"qtypes"`
	Difficulty []int    `json:"difficulty"`
}

func (r modeFilterRequest) filter(limit int) models.QuestionFilter {
	return models.QuestionFilter{
		Subject: r.Subject, MaxLevel: r.MaxLevel,
		WorkIDs: r.WorkIDs, QTypes: r.QTypes, Difficult: r.Difficulty,
		Status: "published", Limit: limit,
	}
}

func modeQuestionMap(q models.Question) gin.H {
	return gin.H{
		"id": q.ID, "workId": q.WorkID, "workTitle": q.WorkTitle,
		"qtype": q.QType, "question": q.Question, "options": q.Options,
		"mode": q.Mode, "difficulty": q.Difficulty,
	}
}

func answerQuestion(q models.Question, index *int, text string) (correct bool, correctIndex *int, correctText, selectedText, errMsg string) {
	if q.Mode == "choice" {
		if q.AnswerIndex == nil {
			return false, nil, "", "", "这道题暂时不能作答"
		}
		if index == nil || *index < 0 || *index > 3 {
			return false, nil, "", "", "请选择一个选项"
		}
		correct = *index == *q.AnswerIndex
		correctIndex = q.AnswerIndex
		correctText = q.Options[*q.AnswerIndex]
		selectedText = q.Options[*index]
		return
	}
	text = strings.TrimSpace(text)
	if text == "" {
		return false, nil, "", "", "请写下答案"
	}
	if len([]rune(text)) > 120 {
		return false, nil, "", "", "答案太长"
	}
	correct = quiz.MatchAnswer(text, q.AnswerText, q.AnswerAccept)
	correctText = q.AnswerText
	selectedText = text
	return
}

// ---------- 单人练习 ----------

func (a *API) startPractice(c *gin.Context) {
	u := currentUser(c)
	var req modeFilterRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if req.Rounds <= 0 {
		req.Rounds = 10
	}
	if req.Rounds > 30 {
		req.Rounds = 30
	}
	questions, err := a.store.PickQuestions(c.Request.Context(), req.filter(req.Rounds))
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if len(questions) == 0 {
		abort(c, http.StatusBadRequest, "这个范围里暂时没有题目，换个条件试试")
		return
	}
	ids := make([]int64, 0, len(questions))
	views := make([]gin.H, 0, len(questions))
	for _, q := range questions {
		ids = append(ids, q.ID)
		views = append(views, modeQuestionMap(q))
	}
	session, err := a.store.CreatePractice(c.Request.Context(), u.ID, ids)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, gin.H{
		"sessionId": session.ID,
		"questions": views,
		"total":     len(views),
		"startedAt": session.StartedAt,
	})
}

func (a *API) getPractice(c *gin.Context) {
	u := currentUser(c)
	session, err := a.store.GetPractice(c.Request.Context(), c.Param("id"), u.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	qs, err := a.store.QuestionsByIDs(c.Request.Context(), session.QuestionIDs)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	views := make([]gin.H, 0, len(session.QuestionIDs))
	for _, id := range session.QuestionIDs {
		if q, ok := qs[id]; ok {
			views = append(views, modeQuestionMap(q))
		}
	}
	answered := make([]models.PracticeAnswer, 0, len(session.Answers))
	for _, answer := range session.Answers {
		answered = append(answered, answer)
	}
	c.JSON(http.StatusOK, gin.H{
		"sessionId": session.ID, "questions": views, "answered": answered,
		"score": session.Score, "correctCount": session.CorrectCount,
		"total": len(views), "finishedAt": session.FinishedAt,
	})
}

func (a *API) answerPractice(c *gin.Context) {
	u := currentUser(c)
	session, err := a.store.GetPractice(c.Request.Context(), c.Param("id"), u.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	var req struct {
		QuestionID int64  `json:"questionId"`
		Index      *int   `json:"index"`
		Text       string `json:"text"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "答案格式不正确")
		return
	}
	if session.FinishedAt != nil {
		abort(c, http.StatusConflict, "这组练习已经完成")
		return
	}
	key := store.PracticeAnswerKey(req.QuestionID)
	if _, exists := session.Answers[key]; exists {
		abort(c, http.StatusConflict, "这道题已经答过了")
		return
	}
	qs, err := a.store.QuestionsByIDs(c.Request.Context(), session.QuestionIDs)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	q, ok := qs[req.QuestionID]
	if !ok {
		abort(c, http.StatusNotFound, "题目不存在")
		return
	}
	correct, correctIndex, correctText, selectedText, msg := answerQuestion(q, req.Index, req.Text)
	if msg != "" {
		abort(c, http.StatusBadRequest, msg)
		return
	}
	points := 0
	if correct {
		points = quiz.BasePoints(q.Difficulty)
	}
	newAnswers := make(map[string]models.PracticeAnswer, len(session.Answers)+1)
	for k, v := range session.Answers {
		newAnswers[k] = v
	}
	newAnswers[key] = models.PracticeAnswer{
		QuestionID: q.ID, Index: req.Index, Text: selectedText, Correct: correct, Points: points,
	}
	score := session.Score + points
	correctCount := session.CorrectCount
	if correct {
		correctCount++
	}
	finished := len(newAnswers) >= len(session.QuestionIDs)
	okSaved, err := a.store.SavePracticeAnswer(c.Request.Context(), session.ID, u.ID, key, newAnswers, score, correctCount, finished)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if !okSaved {
		abort(c, http.StatusConflict, "这道题已经答过了")
		return
	}
	if !u.IsGuest {
		_ = a.store.AddUserScore(c.Request.Context(), u.ID, points)
	}
	if finished && u.IsGuest {
		go func() {
			ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
			defer cancel()
			_ = a.store.DeletePractice(ctx, session.ID)
		}()
	}
	c.JSON(http.StatusOK, gin.H{
		"correct": correct, "correctIndex": correctIndex, "correctText": correctText,
		"selectedText": selectedText, "points": points, "score": score,
		"correctCount": correctCount, "answered": len(newAnswers),
		"total": len(session.QuestionIDs), "finished": finished,
		"explanation": q.Explanation,
	})
}

// ---------- 面对面 PK（左右分屏、同时答题） ----------

type faceRequestError struct {
	status int
	msg    string
}

func (e *faceRequestError) Error() string { return e.msg }

func faceErr(status int, msg string) error { return &faceRequestError{status: status, msg: msg} }

func validateOpponent(c *gin.Context, a *API, username, password string, hostID int64) (models.User, string) {
	opponent, err := a.store.GetUserByUsername(c.Request.Context(), auth.NormalizeUsername(username))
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

type faceStartRequest struct {
	OpponentUsername string `json:"opponentUsername"`
	OpponentPassword string `json:"opponentPassword"`
	OpponentNickname string `json:"opponentNickname"`
	modeFilterRequest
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

func (a *API) beginFaceMatch(c *gin.Context, host, guest models.User, req faceStartRequest) {
	perPlayer := normalizePerPlayer(req.Rounds)
	totalQuestions := perPlayer * 2
	questions, err := a.store.PickQuestions(c.Request.Context(), req.filter(totalQuestions))
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if len(questions) < 2 {
		abort(c, http.StatusBadRequest, "题目不够，至少需要 2 道题")
		return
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
	token := auth.RandomToken(24)
	match, err := a.store.CreateFaceMatch(c.Request.Context(), host.ID, guest.ID, token, ids, assignments)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	state, err := a.faceState(c, &match)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	state["guestToken"] = token
	c.JSON(http.StatusCreated, state)
}

func (a *API) startFaceMatch(c *gin.Context) {
	host := currentUser(c)
	var req faceStartRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	guest, msg := validateOpponent(c, a, req.OpponentUsername, req.OpponentPassword, host.ID)
	if msg != "" {
		abort(c, http.StatusUnauthorized, msg)
		return
	}
	a.beginFaceMatch(c, *host, guest, req)
}

func (a *API) startLocalFaceMatch(c *gin.Context) {
	host := currentUser(c)
	var req faceStartRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	nickname := strings.TrimSpace(req.OpponentNickname)
	if nickname == "" {
		nickname = "玩家二"
	}
	if err := auth.ValidateNickname(nickname); err != nil {
		abort(c, http.StatusBadRequest, "玩家二昵称需为 2-24 个字符")
		return
	}
	hash, err := auth.HashPassword(auth.RandomToken(24))
	if err != nil {
		abort(c, http.StatusInternalServerError, "创建玩家二失败")
		return
	}
	var guest models.User
	for i := 0; i < 5; i++ {
		username := "guest_" + auth.RandomToken(6)
		guest, err = a.store.CreateGuestUser(c.Request.Context(), username, nickname, hash)
		if err == nil {
			break
		}
		if err != store.ErrConflict {
			writeStoreError(c, err)
			return
		}
	}
	if err != nil {
		abort(c, http.StatusInternalServerError, "创建玩家二失败，请重试")
		return
	}
	a.beginFaceMatch(c, *host, guest, req)
}

func (a *API) getFaceMatch(c *gin.Context) {
	host := currentUser(c)
	match, err := a.store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	state, err := a.faceState(c, &match)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, state)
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

// faceNextQuestion returns the first unanswered question assigned to userID.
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

func (a *API) answerFaceMatch(c *gin.Context) {
	host := currentUser(c)
	var req struct {
		GuestToken string `json:"guestToken"`
		QuestionID int64  `json:"questionId"`
		Index      *int   `json:"index"`
		Text       string `json:"text"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "答案格式不正确")
		return
	}
	playerID := host.ID
	if req.GuestToken != "" {
		playerID = 0 // 由锁定后的比赛校验 guestToken
	}

	var reveal gin.H
	updated, err := a.store.MutateFaceMatch(c.Request.Context(), c.Param("id"), host.ID,
		func(m *models.FaceMatch) error {
			if m.Status != "playing" {
				return faceErr(http.StatusConflict, "这场比赛已经结束")
			}
			if req.GuestToken != "" {
				if req.GuestToken != m.GuestToken {
					return faceErr(http.StatusForbidden, "玩家二身份校验失败")
				}
				playerID = m.GuestUserID
			}
			nextID, ok := faceNextQuestion(m, playerID)
			if !ok {
				return faceErr(http.StatusConflict, "你已经答完所有题目")
			}
			if req.QuestionID != nextID {
				return faceErr(http.StatusConflict, "这道题不是你的当前题目，请刷新")
			}
			q, err := a.store.GetQuestion(c.Request.Context(), nextID)
			if err != nil {
				return err
			}
			correct, correctIndex, correctText, selectedText, msg := answerQuestion(q, req.Index, req.Text)
			if msg != "" {
				return faceErr(http.StatusBadRequest, msg)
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
			}
			if playerID == m.HostUserID {
				m.HostQuestionStartedAt = nil
			} else {
				m.GuestQuestionStartedAt = nil
			}
			m.Answers = append(m.Answers, models.FaceAnswer{
				QuestionID: q.ID, UserID: playerID, Index: req.Index, Text: selectedText,
				Correct: correct, Points: points,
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
			if len(m.Answers) >= len(m.QuestionIDs) {
				m.Status = "finished"
			}
			reveal = gin.H{
				"correct": correct, "correctIndex": correctIndex, "correctText": correctText,
				"selectedText": selectedText, "points": points, "speedBonus": speedBonus,
				"streakBonus": streakBonus, "elapsedMs": elapsed, "explanation": q.Explanation,
				"userId": playerID,
			}
			return nil
		})
	if err != nil {
		if fe, ok := err.(*faceRequestError); ok {
			abort(c, fe.status, fe.msg)
			return
		}
		writeStoreError(c, err)
		return
	}

	if updated.Status == "finished" {
		if persistErr := a.persistFaceMatch(c, &updated); persistErr != nil {
			log.Printf("persist face match %s: %v", updated.ID, persistErr)
		}
	}
	state, err := a.faceState(c, &updated)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	state["reveal"] = reveal
	state["playerId"] = playerID
	// 不立即删除双方访客的比赛：前端还需要读取/刷新结算页，
	// 立即删除会让“下一题/查看结果”变成 404。访客账号清理时会级联删除旧比赛。
	c.JSON(http.StatusOK, state)
}

func (a *API) readyFaceMatch(c *gin.Context) {
	host := currentUser(c)
	var req struct {
		GuestToken string `json:"guestToken"`
	}
	_ = c.ShouldBindJSON(&req)
	m, err := a.store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	side := "host"
	playerID := m.HostUserID
	if req.GuestToken != "" {
		if req.GuestToken != m.GuestToken {
			abort(c, http.StatusForbidden, "玩家二身份校验失败")
			return
		}
		side = "guest"
		playerID = m.GuestUserID
	}

	// 已结束或该玩家已经答完全部题目时，返回当前状态即可。
	// 这样旧页面上的“下一题”按钮、重复点击不会制造错误，也不会重置计时。
	if m.Status == "playing" {
		if _, ok := faceNextQuestion(&m, playerID); ok {
			if _, err := a.store.ReadyFaceSide(c.Request.Context(), m.ID, host.ID, side); err != nil {
				writeStoreError(c, err)
				return
			}
			if m, err = a.store.GetFaceMatch(c.Request.Context(), m.ID, host.ID); err != nil {
				writeStoreError(c, err)
				return
			}
		}
	}
	state, err := a.faceState(c, &m)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, state)
}

func (a *API) faceState(c *gin.Context, m *models.FaceMatch) (gin.H, error) {
	questions, err := a.store.QuestionsByIDs(c.Request.Context(), m.QuestionIDs)
	if err != nil {
		return nil, err
	}
	host, err := a.store.GetUserByID(c.Request.Context(), m.HostUserID)
	if err != nil {
		return nil, err
	}
	guest, err := a.store.GetUserByID(c.Request.Context(), m.GuestUserID)
	if err != nil {
		return nil, err
	}
	side := func(u models.User, role string, score, correct int) gin.H {
		out := gin.H{
			"userId": u.ID, "username": u.Username, "nickname": u.Nickname, "avatar": u.Avatar,
			"isGuest": u.IsGuest, "role": role, "score": score, "correctCount": correct,
			"answeredCount": faceAnsweredCount(m, u.ID), "total": faceTotalAssigned(m, u.ID),
			"finished": false,
		}
		if qid, ok := faceNextQuestion(m, u.ID); ok {
			if q, exists := questions[qid]; exists {
				out["question"] = modeQuestionMap(q)
			}
		} else {
			out["finished"] = true
		}
		return out
	}
	state := gin.H{
		"matchId": m.ID, "status": m.Status, "total": len(m.QuestionIDs),
		"host":  side(host, "host", m.HostScore, m.HostCorrect),
		"guest": side(guest, "guest", m.GuestScore, m.GuestCorrect),
	}
	if m.Status == "finished" {
		state["finished"] = true
		state["standings"] = faceStandings(m, host, guest)
	}
	return state, nil
}

func faceStandings(m *models.FaceMatch, host, guest models.User) []gin.H {
	hostRank, guestRank := 1, 2
	hostWon, guestWon := true, false
	if m.GuestScore > m.HostScore || (m.GuestScore == m.HostScore && m.GuestCorrect > m.HostCorrect) {
		hostRank, guestRank = 2, 1
		hostWon, guestWon = false, true
	} else if m.GuestScore == m.HostScore && m.GuestCorrect == m.HostCorrect {
		hostRank, guestRank = 1, 1
		hostWon, guestWon = true, true
	}
	return []gin.H{
		{"userId": host.ID, "nickname": host.Nickname, "avatar": host.Avatar, "isGuest": host.IsGuest, "role": "host", "score": m.HostScore, "correctCount": m.HostCorrect, "rank": hostRank, "won": hostWon},
		{"userId": guest.ID, "nickname": guest.Nickname, "avatar": guest.Avatar, "isGuest": guest.IsGuest, "role": "guest", "score": m.GuestScore, "correctCount": m.GuestCorrect, "rank": guestRank, "won": guestWon},
	}
}

func (a *API) persistFaceMatch(c *gin.Context, m *models.FaceMatch) error {
	host, err := a.store.GetUserByID(c.Request.Context(), m.HostUserID)
	if err != nil {
		return err
	}
	guest, err := a.store.GetUserByID(c.Request.Context(), m.GuestUserID)
	if err != nil {
		return err
	}
	// 双方都是访客时不写排行榜；任一正式账号参与时记录本局。
	if host.IsGuest && guest.IsGuest {
		return nil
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
	players := []store.MatchPlayerResult{
		{UserID: host.ID, Score: m.HostScore, CorrectCount: m.HostCorrect, Rank: hostRank, Won: hostWon},
		{UserID: guest.ID, Score: m.GuestScore, CorrectCount: m.GuestCorrect, Rank: guestRank, Won: guestWon},
	}
	answers := make([]store.MatchAnswerRecord, 0, len(m.Answers))
	for _, ans := range m.Answers {
		answers = append(answers, store.MatchAnswerRecord{
			UserID: ans.UserID, QuestionID: ans.QuestionID, Answer: ans.Text,
			Correct: ans.Correct, ElapsedMS: 0, Points: ans.Points,
		})
	}
	record := store.MatchRecord{
		ID: m.ID, RoomCode: "F2F-" + strings.ToUpper(m.ID[:6]), HostUserID: host.ID,
		// 面对面每人只答一半题目；历史记录里展示“每人题数”，而不是双方合计。
		QuestionCount: faceTotalAssigned(m, host.ID), SecondsPerQuestion: 0,
		Config: gin.H{"mode": "face_to_face"}, StartedAt: m.StartedAt, EndedAt: time.Now(),
		Players: players, Answers: answers,
	}
	return a.store.RecordMatch(c.Request.Context(), record)
}
