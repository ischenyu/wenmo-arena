package admin

import (
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"

	"wenmo-arena/internal/httpx"
	"wenmo-arena/internal/models"
)

func envStatus(v string) string {
	if v == "" {
		return "all"
	}
	return v
}

func (h *Handler) listWorks(c *gin.Context) {
	page := httpx.QueryInt(c.Query("page"), 1, 1, 100000)
	size := httpx.QueryInt(c.Query("pageSize"), 20, 1, 100)
	items, err := h.deps.Store.ListWorks(c.Request.Context(), models.WorkFilter{
		Search: c.Query("search"), Book: c.Query("book"), Unit: c.Query("unit"),
		Status: envStatus(c.Query("status")), Page: page, PageSize: size,
	})
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, items)
}

type workRequest struct {
	Title       string `json:"title"`
	Subject     string `json:"subject"`
	LevelRank   int    `json:"levelRank"`
	LevelName   string `json:"levelName"`
	Book        string `json:"book"`
	Unit        string `json:"unit"`
	Description string `json:"description"`
	Difficulty  int    `json:"difficulty"`
	Status      string `json:"status"`
}

var workSubjects = map[string]bool{
	"chinese": true, "english": true, "math": true,
	"physics": true, "chemistry": true, "biology": true,
}

func (r workRequest) validate(c *gin.Context) (workRequest, bool) {
	r.Title = strings.TrimSpace(r.Title)
	r.Subject = strings.TrimSpace(r.Subject)
	if r.Subject != "" && !workSubjects[r.Subject] {
		httpx.Abort(c, http.StatusBadRequest, "学科不在支持范围内")
		return r, false
	}
	if r.LevelRank < 0 || r.LevelRank > 100 {
		httpx.Abort(c, http.StatusBadRequest, "级别不正确")
		return r, false
	}
	if r.LevelRank == 0 {
		r.LevelName = ""
	} else if r.LevelName == "" {
		r.LevelName = map[int]string{1: "初中", 2: "高中"}[r.LevelRank]
	}
	if r.Title == "" || len([]rune(r.Title)) > 120 {
		httpx.Abort(c, http.StatusBadRequest, "作品标题需为 1-120 个字符")
		return r, false
	}
	if r.Status != "" && r.Status != "published" && r.Status != "draft" {
		httpx.Abort(c, http.StatusBadRequest, "状态只能是 published 或 draft")
		return r, false
	}
	if r.Difficulty < 1 || r.Difficulty > 3 {
		r.Difficulty = 2
	}
	return r, true
}

func (h *Handler) createWork(c *gin.Context) {
	u := httpx.CurrentUser(c)
	var req workRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "作品信息格式不正确")
		return
	}
	req, ok := req.validate(c)
	if !ok {
		return
	}
	w, err := h.deps.Store.CreateWork(c.Request.Context(), models.Work{
		Title: req.Title, Subject: req.Subject, LevelRank: req.LevelRank, LevelName: req.LevelName,
		Book: strings.TrimSpace(req.Book), Unit: strings.TrimSpace(req.Unit),
		Description: strings.TrimSpace(req.Description), Difficulty: req.Difficulty,
		Status: req.Status, Source: "custom",
	}, u.ID)
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusCreated, w)
}

func (h *Handler) updateWork(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	var req workRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		httpx.Abort(c, http.StatusBadRequest, "作品信息格式不正确")
		return
	}
	req, ok = req.validate(c)
	if !ok {
		return
	}
	w, err := h.deps.Store.UpdateWork(c.Request.Context(), id, models.Work{
		Title: req.Title, Subject: req.Subject, LevelRank: req.LevelRank, LevelName: req.LevelName,
		Book: strings.TrimSpace(req.Book), Unit: strings.TrimSpace(req.Unit),
		Description: strings.TrimSpace(req.Description), Difficulty: req.Difficulty, Status: req.Status,
	})
	if err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, w)
}

func (h *Handler) deleteWork(c *gin.Context) {
	id, ok := httpx.ParsePathID(c, "id")
	if !ok {
		return
	}
	if err := h.deps.Store.DeleteWork(c.Request.Context(), id); err != nil {
		httpx.StoreError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"ok": true})
}
