// Package practice owns solo practice sessions.
package practice

import (
	"context"
	"net/http"
	"time"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/modes"
	"wenmo-arena/internal/quiz"
	"wenmo-arena/internal/store"
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	group := api.Group("/practice", h.deps.RequireAuth())
	group.POST("", h.deps.RateLimit("practice", 60, 10*time.Minute), h.start)
	group.GET("/:id", h.get)
	group.POST("/:id/answer", h.answer)
}

func (h *Handler) start(c *gin.Context) {
	u := httpx.CurrentUser(c)
	var req modes.FilterRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "参数格式不正确")
		return
	}
	if req.Rounds <= 0 {
		req.Rounds = 10
	}
	if req.Rounds > 30 {
		req.Rounds = 30
	}
	questions, err := h.deps.Store.PickQuestions(c.Request.Context(), req.Filter(req.Rounds))
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if len(questions) == 0 {
		httpx.Abort(c, http.StatusBadRequest, "这个范围里暂时没有题目，换个条件试试")
		return
	}
	ids := make([]int64, 0, len(questions))
	views := make([]gin.H, 0, len(questions))
	for _, q := range questions {
		ids = append(ids, q.ID)
		views = append(views, modes.QuestionMap(q))
	}
	session, err := h.deps.Store.CreatePractice(c.Request.Context(), u.ID, ids)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, gin.H{
		"sessionId": session.ID, "questions": views, "total": len(views), "startedAt": session.StartedAt,
	})
}

func (h *Handler) get(c *gin.Context) {
	u := httpx.CurrentUser(c)
	session, err := h.deps.Store.GetPractice(c.Request.Context(), c.Param("id"), u.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	qs, err := h.deps.Store.QuestionsByIDs(c.Request.Context(), session.QuestionIDs)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	views := make([]gin.H, 0, len(session.QuestionIDs))
	for _, id := range session.QuestionIDs {
		if q, ok := qs[id]; ok {
			views = append(views, modes.QuestionMap(q))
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

func (h *Handler) answer(c *gin.Context) {
	u := httpx.CurrentUser(c)
	session, err := h.deps.Store.GetPractice(c.Request.Context(), c.Param("id"), u.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	var req struct {
		QuestionID int64  `json:"questionId"`
		Index      *int   `json:"index"`
		Text       string `json:"text"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "答案格式不正确")
		return
	}
	if session.FinishedAt != nil {
		httpx.Abort(c, http.StatusConflict, "这组练习已经完成")
		return
	}
	key := store.PracticeAnswerKey(req.QuestionID)
	if _, exists := session.Answers[key]; exists {
		httpx.Abort(c, http.StatusConflict, "这道题已经答过了")
		return
	}
	qs, err := h.deps.Store.QuestionsByIDs(c.Request.Context(), session.QuestionIDs)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	q, ok := qs[req.QuestionID]
	if !ok {
		httpx.Abort(c, http.StatusNotFound, "题目不存在")
		return
	}
	correct, correctIndex, correctText, selectedText, msg := modes.Answer(q, req.Index, req.Text)
	if msg != "" {
		httpx.Abort(c, http.StatusBadRequest, msg)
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
	okSaved, err := h.deps.Store.SavePracticeAnswer(c.Request.Context(), session.ID, u.ID, key, newAnswers, score, correctCount, finished)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if !okSaved {
		httpx.Abort(c, http.StatusConflict, "这道题已经答过了")
		return
	}
	if !u.IsGuest {
		_ = h.deps.Store.AddUserScore(c.Request.Context(), u.ID, points)
	}
	if finished && u.IsGuest {
		go func() {
			ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
			defer cancel()
			_ = h.deps.Store.DeletePractice(ctx, session.ID)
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
