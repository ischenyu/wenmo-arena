package httpapi

import (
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
	WorkIDs    []int64  `json:"workIds"`
	QTypes     []string `json:"qtypes"`
	Difficulty []int    `json:"difficulty"`
}

func (r modeFilterRequest) filter(limit int) models.QuestionFilter {
	return models.QuestionFilter{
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
	c.JSON(http.StatusOK, gin.H{
		"correct": correct, "correctIndex": correctIndex, "correctText": correctText,
		"selectedText": selectedText, "points": points, "score": score,
		"correctCount": correctCount, "answered": len(newAnswers),
		"total": len(session.QuestionIDs), "finished": finished,
		"explanation": q.Explanation,
	})
}

// ---------- 面对面 PK ----------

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

func (a *API) startFaceMatch(c *gin.Context) {
	host := currentUser(c)
	var req struct {
		OpponentUsername string `json:"opponentUsername"`
		OpponentPassword string `json:"opponentPassword"`
		modeFilterRequest
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	guest, msg := validateOpponent(c, a, req.OpponentUsername, req.OpponentPassword, host.ID)
	if msg != "" {
		abort(c, http.StatusUnauthorized, msg)
		return
	}
	perPlayer := req.Rounds
	if perPlayer < 4 {
		perPlayer = 6
	}
	if perPlayer > 10 {
		perPlayer = 10
	}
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
	state, err := a.faceState(c, &match, host.ID, guest)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	state["guestToken"] = token
	c.JSON(http.StatusCreated, state)
}

func (a *API) getFaceMatch(c *gin.Context) {
	host := currentUser(c)
	match, err := a.store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	guest, err := a.store.GetUserByID(c.Request.Context(), match.GuestUserID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	state, err := a.faceState(c, &match, host.ID, guest)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, state)
}

func (a *API) answerFaceMatch(c *gin.Context) {
	host := currentUser(c)
	match, err := a.store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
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
	if match.Status != "playing" {
		abort(c, http.StatusConflict, "这场比赛已经结束")
		return
	}
	if match.CurrentIndex >= len(match.QuestionIDs) {
		abort(c, http.StatusConflict, "没有下一题了")
		return
	}
	playerID := host.ID
	if req.GuestToken != "" {
		if req.GuestToken != match.GuestToken {
			abort(c, http.StatusForbidden, "对手身份校验失败")
			return
		}
		playerID = match.GuestUserID
	}
	if match.Assignments[match.CurrentIndex] != playerID {
		abort(c, http.StatusForbidden, "还没轮到你答题")
		return
	}
	if len(match.Answers) > match.CurrentIndex {
		abort(c, http.StatusConflict, "这道题已经答过了")
		return
	}
	if req.QuestionID != match.QuestionIDs[match.CurrentIndex] {
		abort(c, http.StatusBadRequest, "题目不匹配")
		return
	}
	q, err := a.store.GetQuestion(c.Request.Context(), req.QuestionID)
	if err != nil {
		writeStoreError(c, err)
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
	answers := append([]models.FaceAnswer(nil), match.Answers...)
	answers = append(answers, models.FaceAnswer{
		QuestionID: q.ID, UserID: playerID, Index: req.Index, Text: selectedText,
		Correct: correct, Points: points,
	})
	hostScore, guestScore := match.HostScore, match.GuestScore
	hostCorrect, guestCorrect := match.HostCorrect, match.GuestCorrect
	if playerID == host.ID {
		hostScore += points
		if correct {
			hostCorrect++
		}
	} else {
		guestScore += points
		if correct {
			guestCorrect++
		}
	}
	ok, err := a.store.SaveFaceAnswer(c.Request.Context(), match.ID, host.ID, match.CurrentIndex,
		answers, hostScore, guestScore, hostCorrect, guestCorrect)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if !ok {
		abort(c, http.StatusConflict, "这道题已经答过了")
		return
	}
	nextUserID := int64(0)
	if match.CurrentIndex+1 < len(match.Assignments) {
		nextUserID = match.Assignments[match.CurrentIndex+1]
	}
	c.JSON(http.StatusOK, gin.H{
		"correct": correct, "correctIndex": correctIndex, "correctText": correctText,
		"selectedText": selectedText, "points": points,
		"explanation": q.Explanation, "nextUserId": nextUserID,
		"scores": gin.H{"host": hostScore, "guest": guestScore},
	})
}

func (a *API) nextFaceMatch(c *gin.Context) {
	host := currentUser(c)
	match, err := a.store.GetFaceMatch(c.Request.Context(), c.Param("id"), host.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	guest, err := a.store.GetUserByID(c.Request.Context(), match.GuestUserID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if match.Status == "finished" {
		state, _ := a.faceState(c, &match, host.ID, guest)
		c.JSON(http.StatusOK, state)
		return
	}
	if len(match.Answers) != match.CurrentIndex+1 {
		abort(c, http.StatusConflict, "请先完成当前题目")
		return
	}
	nextIndex := match.CurrentIndex + 1
	status := "playing"
	if nextIndex >= len(match.QuestionIDs) {
		status = "finished"
	}
	ok, err := a.store.AdvanceFace(c.Request.Context(), match.ID, host.ID, match.CurrentIndex, nextIndex, status)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if !ok {
		abort(c, http.StatusConflict, "进度已变化，请刷新")
		return
	}
	match.CurrentIndex = nextIndex
	match.Status = status
	if status == "finished" {
		if err := a.persistFaceMatch(c, &match); err != nil {
			log.Printf("persist face match %s: %v", match.ID, err)
		}
	}
	state, err := a.faceState(c, &match, host.ID, guest)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, state)
}

func (a *API) faceState(c *gin.Context, m *models.FaceMatch, hostID int64, guest models.User) (gin.H, error) {
	questions, err := a.store.QuestionsByIDs(c.Request.Context(), m.QuestionIDs)
	if err != nil {
		return nil, err
	}
	host, err := a.store.GetUserByID(c.Request.Context(), hostID)
	if err != nil {
		return nil, err
	}
	players := []gin.H{
		{"userId": host.ID, "username": host.Username, "nickname": host.Nickname, "avatar": host.Avatar, "role": "host", "score": m.HostScore, "correctCount": m.HostCorrect},
		{"userId": guest.ID, "username": guest.Username, "nickname": guest.Nickname, "avatar": guest.Avatar, "role": "guest", "score": m.GuestScore, "correctCount": m.GuestCorrect},
	}
	state := gin.H{
		"matchId": m.ID, "status": m.Status, "players": players,
		"index": m.CurrentIndex + 1, "total": len(m.QuestionIDs),
		"hostScore": m.HostScore, "guestScore": m.GuestScore,
	}
	if m.Status == "finished" || m.CurrentIndex >= len(m.QuestionIDs) {
		state["finished"] = true
		state["standings"] = faceStandings(m, host, guest)
		return state, nil
	}
	currentQuestion := m.QuestionIDs[m.CurrentIndex]
	q := questions[currentQuestion]
	state["currentUserId"] = m.Assignments[m.CurrentIndex]
	state["currentRole"] = "host"
	if m.Assignments[m.CurrentIndex] == m.GuestUserID {
		state["currentRole"] = "guest"
	}
	state["question"] = modeQuestionMap(q)
	state["answered"] = len(m.Answers) > m.CurrentIndex
	if len(m.Answers) > m.CurrentIndex {
		answer := m.Answers[m.CurrentIndex]
		nextUserID := int64(0)
		if m.CurrentIndex+1 < len(m.Assignments) {
			nextUserID = m.Assignments[m.CurrentIndex+1]
		}
		state["nextUserId"] = nextUserID
		view := gin.H{
			"correct": answer.Correct, "selectedText": answer.Text, "points": answer.Points,
			"correctText": q.AnswerText, "explanation": q.Explanation,
		}
		if q.Mode == "choice" && q.AnswerIndex != nil {
			view["correctIndex"] = *q.AnswerIndex
			view["correctText"] = q.Options[*q.AnswerIndex]
		}
		state["lastAnswer"] = view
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
		hostWon, guestWon = true, false
	}
	return []gin.H{
		{"userId": host.ID, "nickname": host.Nickname, "avatar": host.Avatar, "role": "host", "score": m.HostScore, "correctCount": m.HostCorrect, "rank": hostRank, "won": hostWon},
		{"userId": guest.ID, "nickname": guest.Nickname, "avatar": guest.Avatar, "role": "guest", "score": m.GuestScore, "correctCount": m.GuestCorrect, "rank": guestRank, "won": guestWon},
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
		QuestionCount: len(m.QuestionIDs), SecondsPerQuestion: 0,
		Config: gin.H{"mode": "face_to_face"}, StartedAt: m.StartedAt, EndedAt: time.Now(),
		Players: players, Answers: answers,
	}
	return a.store.RecordMatch(c.Request.Context(), record)
}
