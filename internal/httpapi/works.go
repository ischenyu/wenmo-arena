package httpapi

import (
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/models"
)

func (a *API) listWorks(c *gin.Context) {
	page := parseQueryInt(c.Query("page"), 1, 1, 100000)
	size := parseQueryInt(c.Query("pageSize"), 12, 1, 100)
	items, err := a.store.ListWorks(c.Request.Context(), models.WorkFilter{
		Search: c.Query("search"), Subject: c.Query("subject"), Book: c.Query("book"), Unit: c.Query("unit"),
		MaxLevel: parseQueryInt(c.Query("maxLevel"), 0, 0, 100),
		Status:   "published", Page: page, PageSize: size,
	})
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, items)
}

func (a *API) getWork(c *gin.Context) {
	id, ok := parsePathID(c, "id")
	if !ok {
		return
	}
	w, err := a.store.GetWork(c.Request.Context(), id)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if w.Status != "published" {
		abort(c, http.StatusNotFound, "作品不存在或未发布")
		return
	}
	c.JSON(http.StatusOK, w)
}

func (a *API) publicQuestions(c *gin.Context) {
	id, ok := parsePathID(c, "id")
	if !ok {
		return
	}
	w, err := a.store.GetWork(c.Request.Context(), id)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	if w.Status != "published" {
		abort(c, http.StatusNotFound, "作品不存在或未发布")
		return
	}
	page := parseQueryInt(c.Query("page"), 1, 1, 100000)
	size := parseQueryInt(c.Query("pageSize"), 20, 1, 100)
	pageData, err := a.store.ListQuestions(c.Request.Context(), models.QuestionFilter{
		WorkID: id, Status: "published", Page: page, PageSize: size,
	})
	if err != nil {
		writeStoreError(c, err)
		return
	}
	items := make([]gin.H, 0, len(pageData.Items))
	for _, q := range pageData.Items {
		items = append(items, publicQuestionMap(q))
	}
	c.JSON(http.StatusOK, gin.H{
		"work":     w,
		"items":    items,
		"total":    pageData.Total,
		"page":     page,
		"pageSize": size,
	})
}

func publicQuestionMap(q models.Question) gin.H {
	return gin.H{
		"id":         q.ID,
		"workId":     q.WorkID,
		"workTitle":  q.WorkTitle,
		"qtype":      q.QType,
		"question":   q.Question,
		"options":    q.Options,
		"mode":       q.Mode,
		"difficulty": q.Difficulty,
		"status":     q.Status,
	}
}

func (a *API) adminListWorks(c *gin.Context) {
	page := parseQueryInt(c.Query("page"), 1, 1, 100000)
	size := parseQueryInt(c.Query("pageSize"), 20, 1, 100)
	items, err := a.store.ListWorks(c.Request.Context(), models.WorkFilter{
		Search: c.Query("search"), Book: c.Query("book"), Unit: c.Query("unit"),
		Status: envStatus(c.Query("status")), Page: page, PageSize: size,
	})
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, items)
}

func envStatus(v string) string {
	if v == "" {
		return "all"
	}
	return v
}

type workRequest struct {
	Title       string `json:"title"`
	Book        string `json:"book"`
	Unit        string `json:"unit"`
	Description string `json:"description"`
	Difficulty  int    `json:"difficulty"`
	Status      string `json:"status"`
}

func (a *API) adminCreateWork(c *gin.Context) {
	u := currentUser(c)
	var req workRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "作品信息格式不正确")
		return
	}
	req.Title = strings.TrimSpace(req.Title)
	if req.Title == "" || len([]rune(req.Title)) > 120 {
		abort(c, http.StatusBadRequest, "作品标题需为 1-120 个字符")
		return
	}
	if req.Status != "" && req.Status != "published" && req.Status != "draft" {
		abort(c, http.StatusBadRequest, "状态只能是 published 或 draft")
		return
	}
	if req.Difficulty < 1 || req.Difficulty > 3 {
		req.Difficulty = 2
	}
	w, err := a.store.CreateWork(c.Request.Context(), models.Work{
		Title: req.Title, Book: strings.TrimSpace(req.Book), Unit: strings.TrimSpace(req.Unit),
		Description: strings.TrimSpace(req.Description), Difficulty: req.Difficulty,
		Status: req.Status, Source: "custom",
	}, u.ID)
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, w)
}

func (a *API) adminUpdateWork(c *gin.Context) {
	id, ok := parsePathID(c, "id")
	if !ok {
		return
	}
	var req workRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		abort(c, http.StatusBadRequest, "作品信息格式不正确")
		return
	}
	req.Title = strings.TrimSpace(req.Title)
	if req.Title == "" || len([]rune(req.Title)) > 120 {
		abort(c, http.StatusBadRequest, "作品标题需为 1-120 个字符")
		return
	}
	if req.Status != "" && req.Status != "published" && req.Status != "draft" {
		abort(c, http.StatusBadRequest, "状态只能是 published 或 draft")
		return
	}
	if req.Difficulty < 1 || req.Difficulty > 3 {
		req.Difficulty = 2
	}
	w, err := a.store.UpdateWork(c.Request.Context(), id, models.Work{
		Title: req.Title, Book: strings.TrimSpace(req.Book), Unit: strings.TrimSpace(req.Unit),
		Description: strings.TrimSpace(req.Description), Difficulty: req.Difficulty, Status: req.Status,
	})
	if err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, w)
}

func (a *API) adminDeleteWork(c *gin.Context) {
	id, ok := parsePathID(c, "id")
	if !ok {
		return
	}
	if err := a.store.DeleteWork(c.Request.Context(), id); err != nil {
		writeStoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}
