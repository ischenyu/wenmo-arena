package duel

import (
	"log"
	"net/http"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/modes"
	"wenmo-arena/internal/quiz"
	"wenmo-arena/internal/store"
)

type faceRequestError struct {
	status int
	msg    string
}

func (e *faceRequestError) Error() string { return e.msg }

func faceErr(status int, msg string) error { return &faceRequestError{status: status, msg: msg} }

func (h *Handler) answer(c *gin.Context) {
	host := httpx.CurrentUser(c)
	var req struct {
		GuestToken string `json:"guestToken"`
		QuestionID int64  `json:"questionId"`
		Index      *int   `json:"index"`
		Text       string `json:"text"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "答案格式不正确")
		return
	}
	playerID := host.ID
	if req.GuestToken != "" {
		playerID = 0 // validated against the locked match below
	}

	var reveal gin.H
	updated, err := h.deps.Store.MutateFaceMatch(c.Request.Context(), c.Param("id"), host.ID,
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
			nextID, ok := nextQuestion(m, playerID)
			if !ok {
				return faceErr(http.StatusConflict, "你已经答完所有题目")
			}
			if req.QuestionID != nextID {
				return faceErr(http.StatusConflict, "这道题不是你的当前题目，请刷新")
			}
			q, err := h.deps.Store.GetQuestion(c.Request.Context(), nextID)
			if err != nil {
				return err
			}
			correct, correctIndex, correctText, selectedText, msg := modes.Answer(q, req.Index, req.Text)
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
			streak := previousStreak(m, playerID)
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
			httpx.Abort(c, fe.status, fe.msg)
			return
		}
		httpx.StoreError(c, err)
		return
	}

	if updated.Status == "finished" {
		if persistErr := h.persist(c, &updated); persistErr != nil {
			log.Printf("persist face match %s: %v", updated.ID, persistErr)
		}
	}
	state, err := h.state(c, &updated)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	state["reveal"] = reveal
	state["playerId"] = playerID
	// Deliberately do not delete an all-guest match here: the client still
	// needs to render and refresh the result screen. Guest cleanup cascades.
	c.JSON(http.StatusOK, state)
}

func previousStreak(m *models.FaceMatch, userID int64) int {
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

// nextQuestion returns the first unanswered question assigned to userID.
func nextQuestion(m *models.FaceMatch, userID int64) (int64, bool) {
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

func answeredCount(m *models.FaceMatch, userID int64) int {
	n := 0
	for _, ans := range m.Answers {
		if ans.UserID == userID {
			n++
		}
	}
	return n
}

func totalAssigned(m *models.FaceMatch, userID int64) int {
	n := 0
	for _, uid := range m.Assignments {
		if uid == userID {
			n++
		}
	}
	return n
}

func (h *Handler) state(c *gin.Context, m *models.FaceMatch) (gin.H, error) {
	questions, err := h.deps.Store.QuestionsByIDs(c.Request.Context(), m.QuestionIDs)
	if err != nil {
		return nil, err
	}
	host, err := h.deps.Store.GetUserByID(c.Request.Context(), m.HostUserID)
	if err != nil {
		return nil, err
	}
	guest, err := h.deps.Store.GetUserByID(c.Request.Context(), m.GuestUserID)
	if err != nil {
		return nil, err
	}
	side := func(u models.User, role string, score, correct int) gin.H {
		out := gin.H{
			"userId": u.ID, "username": u.Username, "nickname": u.Nickname, "avatar": u.Avatar,
			"isGuest": u.IsGuest, "role": role, "score": score, "correctCount": correct,
			"answeredCount": answeredCount(m, u.ID), "total": totalAssigned(m, u.ID), "finished": false,
		}
		if qid, ok := nextQuestion(m, u.ID); ok {
			if q, exists := questions[qid]; exists {
				out["question"] = modes.QuestionMap(q)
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
		state["standings"] = standings(m, host, guest)
	}
	return state, nil
}

func standings(m *models.FaceMatch, host, guest models.User) []gin.H {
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
		{"userId": host.ID, "nickname": host.Nickname, "avatar": host.Avatar, "isGuest": host.IsGuest,
			"role": "host", "score": m.HostScore, "correctCount": m.HostCorrect, "rank": hostRank, "won": hostWon},
		{"userId": guest.ID, "nickname": guest.Nickname, "avatar": guest.Avatar, "isGuest": guest.IsGuest,
			"role": "guest", "score": m.GuestScore, "correctCount": m.GuestCorrect, "rank": guestRank, "won": guestWon},
	}
}

func (h *Handler) persist(c *gin.Context, m *models.FaceMatch) error {
	host, err := h.deps.Store.GetUserByID(c.Request.Context(), m.HostUserID)
	if err != nil {
		return err
	}
	guest, err := h.deps.Store.GetUserByID(c.Request.Context(), m.GuestUserID)
	if err != nil {
		return err
	}
	// Two guests do not enter the leaderboard; any registered participant does.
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
		// Each side only answers half the questions; history shows per-player count.
		QuestionCount: totalAssigned(m, host.ID), SecondsPerQuestion: 0,
		Config: gin.H{"mode": "face_to_face"}, StartedAt: m.StartedAt, EndedAt: time.Now(),
		Players: players, Answers: answers,
	}
	return h.deps.Store.RecordMatch(c.Request.Context(), record)
}
