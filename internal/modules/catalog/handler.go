// Package catalog exposes published works, subjects and question metadata.
package catalog

import (
	"net/http"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
)

type Handler struct {
	deps *httpx.Deps
}

func New(deps *httpx.Deps) *Handler { return &Handler{deps: deps} }

func (h *Handler) Register(api *gin.RouterGroup) {
	api.GET("/subjects", h.subjects)
	api.GET("/books", h.books)
	api.GET("/works", h.listWorks)
	api.GET("/works/:id", h.getWork)
	api.GET("/works/:id/questions", h.publicQuestions)
	api.GET("/question-types", h.questionTypes)
}

func (h *Handler) subjects(c *gin.Context) {
	items, err := h.deps.Store.ListSubjects(c.Request.Context())
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (h *Handler) books(c *gin.Context) {
	items, err := h.deps.Store.Books(c.Request.Context(), c.Query("subject"),
		httpx.QueryInt(c.Query("maxLevel"), 0, 0, 100))
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (h *Handler) questionTypes(c *gin.Context) {
	items, err := h.deps.Store.QuestionTypes(c.Request.Context(), c.Query("subject"))
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func (h *Handler) listWorks(c *gin.Context) {
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 12, 1, 100)
	items, err := h.deps.Store.ListWorks(c.Request.Context(), models.WorkFilter{
		Search: c.Query("search"), Subject: c.Query("subject"), Book: c.Query("book"), Unit: c.Query("unit"),
		MaxLevel: httpx.QueryInt(c.Query("maxLevel"), 0, 0, 100),
		Status:   "published", Page: page, PageSize: size,
	})
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, items)
}

func (h *Handler) getWork(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	w, err := h.deps.Store.GetWork(c.Request.Context(), id)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if w.Status != "published" {
		httpx.Abort(c, http.StatusNotFound, "作品不存在或未发布")
		return
	}
	c.JSON(http.StatusOK, w)
}

func (h *Handler) publicQuestions(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	w, err := h.deps.Store.GetWork(c.Request.Context(), id)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	if w.Status != "published" {
		httpx.Abort(c, http.StatusNotFound, "作品不存在或未发布")
		return
	}
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 20, 1, 100)
	pageData, err := h.deps.Store.ListQuestions(c.Request.Context(), models.QuestionFilter{
		WorkID: id, Status: "published", Page: page, PageSize: size,
	})
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	items := make([]gin.H, 0, len(pageData.Items))
	for _, q := range pageData.Items {
		items = append(items, publicQuestionMap(q))
	}
	c.JSON(http.StatusOK, gin.H{
		"work": w, "items": items, "total": pageData.Total, "page": page, "pageSize": size,
	})
}

func publicQuestionMap(q models.Question) gin.H {
	return gin.H{
		"id": q.ID, "workId": q.WorkID, "workTitle": q.WorkTitle, "qtype": q.QType,
		"question": q.Question, "options": q.Options, "mode": q.Mode,
		"difficulty": q.Difficulty, "status": q.Status,
		"figure": q.Figure, "optionFigures": q.OptionFigures, "hideChoiceText": q.HideChoiceText,
	}
}
