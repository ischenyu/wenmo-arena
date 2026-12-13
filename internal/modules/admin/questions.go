package admin

import (
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
)

func (h *Handler) listQuestions(c *gin.Context) {
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 20, 1, 100)
	workID, _ := httpx.OptionalID(c.Query("workId"))
	items, err := h.deps.Store.ListQuestions(c.Request.Context(), models.QuestionFilter{
		WorkID: workID, Search: c.Query("search"), QType: c.Query("qtype"),
		Status: envStatus(c.Query("status")), Page: page, PageSize: size,
	})
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, items)
}

type questionRequest struct {
	WorkID       int64    `json:"workId"`
	Seq          *int     `json:"seq"`
	QType        string   `json:"qtype"`
	Question     string   `json:"question"`
	Options      []string `json:"options"`
	AnswerIndex  *int     `json:"answerIndex"`
	AnswerText   string   `json:"answerText"`
	AnswerAccept string   `json:"answerAccept"`
	Explanation  string   `json:"explanation"`
	Difficulty   int      `json:"difficulty"`
	Status       string   `json:"status"`
}

func (req *questionRequest) model() (models.Question, string) {
	q := models.Question{
		WorkID: req.WorkID, Seq: req.Seq, QType: strings.TrimSpace(req.QType),
		Question: strings.TrimSpace(req.Question), AnswerIndex: req.AnswerIndex,
		AnswerText: strings.TrimSpace(req.AnswerText), AnswerAccept: strings.TrimSpace(req.AnswerAccept),
		Explanation: strings.TrimSpace(req.Explanation), Difficulty: req.Difficulty,
		Status: req.Status, Source: "custom",
	}
	if q.Status == "" {
		q.Status = "published"
	}
	if q.Difficulty < 1 || q.Difficulty > 3 {
		q.Difficulty = 2
	}
	nonEmpty := 0
	for i := 0; i < 4; i++ {
		if i < len(req.Options) {
			q.Options[i] = strings.TrimSpace(req.Options[i])
		}
		if q.Options[i] != "" {
			nonEmpty++
		}
	}
	if q.WorkID <= 0 {
		return q, "请选择所属作品"
	}
	if len([]rune(q.Question)) < 2 {
		return q, "题干至少需要 2 个字符"
	}
	if q.QType == "" {
		return q, "请选择题型"
	}
	if q.Status != "published" && q.Status != "draft" {
		return q, "状态只能是 published 或 draft"
	}
	switch nonEmpty {
	case 4:
		if q.AnswerIndex == nil || *q.AnswerIndex < 0 || *q.AnswerIndex > 3 {
			return q, "选择题必须设置 0-3 的正确选项下标"
		}
		if q.AnswerText == "" {
			q.AnswerText = q.Options[*q.AnswerIndex]
		}
	case 0:
		if q.AnswerText == "" {
			return q, "输入题必须填写参考答案"
		}
		q.AnswerIndex = nil
		q.AnswerAccept = strings.Join(splitAccepted(q.AnswerAccept), "\n")
	default:
		return q, "四个选项必须全部填写，或全部留空（输入题）"
	}
	return q, ""
}

func splitAccepted(raw string) []string {
	fields := strings.FieldsFunc(raw, func(r rune) bool { return r == '\n' || r == '|' })
	out := make([]string, 0, len(fields))
	for _, f := range fields {
		if f = strings.TrimSpace(f); f != "" {
			out = append(out, f)
		}
	}
	return out
}

func (h *Handler) createQuestion(c *gin.Context) {
	u := httpx.CurrentUser(c)
	var req questionRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "题目格式不正确")
		return
	}
	q, msg := req.model()
	if msg != "" {
		httpx.Abort(c, http.StatusBadRequest, msg)
		return
	}
	out, err := h.deps.Store.CreateQuestion(c.Request.Context(), q, u.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, out)
}

func (h *Handler) updateQuestion(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	var req questionRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "题目格式不正确")
		return
	}
	q, msg := req.model()
	if msg != "" {
		httpx.Abort(c, http.StatusBadRequest, msg)
		return
	}
	out, err := h.deps.Store.UpdateQuestion(c.Request.Context(), id, q)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, out)
}

func (h *Handler) deleteQuestion(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	if err := h.deps.Store.DeleteQuestion(c.Request.Context(), id); err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}
