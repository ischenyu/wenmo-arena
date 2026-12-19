// Package gameplay contains the business rules shared by the REST handlers and
// the WebSocket mode protocol for solo practice and face-to-face matches.
package gameplay

import (
	"context"
	"encoding/json"
	"errors"
	"log"
	"net/http"
	"strings"
	"time"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/modes"
	"wenmo-arena/internal/store"
)

const (
	ModeStandard = "standard"
	ModeExtreme  = "extreme"
)

type Service struct {
	Store *store.Store
	Auth  *auth.Service
	Cfg   *config.Config
}

func New(st *store.Store, authSvc *auth.Service, cfg *config.Config) *Service {
	return &Service{Store: st, Auth: authSvc, Cfg: cfg}
}

type RequestError struct {
	Status int
	Msg    string
}

func (e *RequestError) Error() string { return e.Msg }

func fail(status int, msg string) error { return &RequestError{Status: status, Msg: msg} }

// ModeRequest is the common filter payload for practice/face start requests.
type ModeRequest struct {
	modes.FilterRequest
	Mode            string `json:"mode"`
	DurationMinutes int    `json:"durationMinutes"`
}

func (r ModeRequest) normalized() (string, int, error) {
	mode := strings.ToLower(strings.TrimSpace(r.Mode))
	if mode == "" {
		mode = ModeStandard
	}
	if mode != ModeStandard && mode != ModeExtreme {
		return "", 0, fail(http.StatusBadRequest, "模式只能是 standard 或 extreme")
	}
	minutes := r.DurationMinutes
	if mode == ModeStandard {
		minutes = 0
	} else if minutes < 1 || minutes > 10 {
		return "", 0, fail(http.StatusBadRequest, "极限模式时长需为 1-10 分钟")
	}
	return mode, minutes, nil
}

func filterConfig(f modes.FilterRequest) map[string]any {
	raw, _ := json.Marshal(f)
	out := map[string]any{}
	_ = json.Unmarshal(raw, &out)
	return out
}

func filterFromConfig(cfg map[string]any) modes.FilterRequest {
	var f modes.FilterRequest
	raw, _ := json.Marshal(cfg)
	_ = json.Unmarshal(raw, &f)
	return f
}

func (s *Service) record(ctx context.Context, ip string, event models.ActivityEvent) {
	if s.Store == nil || event.EventType == "" {
		return
	}
	event.IP = ip
	if err := s.Store.RecordActivity(ctx, event); err != nil {
		log.Printf("record activity %s: %v", event.EventType, err)
	}
}

func ptrUserID(id int64) *int64 { return &id }

func questionViews(qs []models.Question) []map[string]any {
	out := make([]map[string]any, 0, len(qs))
	for _, q := range qs {
		out = append(out, modes.QuestionMap(q))
	}
	return out
}

func mapHRaw(v any) map[string]any {
	if m, ok := v.(map[string]any); ok {
		return m
	}
	raw, _ := json.Marshal(v)
	m := map[string]any{}
	_ = json.Unmarshal(raw, &m)
	return m
}

func statusErr(err error) (int, string) {
	var re *RequestError
	if errors.As(err, &re) {
		return re.Status, re.Msg
	}
	return 0, ""
}

func (s *Service) recordAnswer(ctx context.Context, ip string, u *models.User, questionID int64, subject, mode string, correct bool, points int) {
	ev := models.ActivityEvent{
		UserID: ptrUserID(u.ID), EventType: mode + "_answer", Mode: mode, Subject: subject,
		QuestionID: &questionID, Correct: &correct, Points: points,
	}
	s.record(ctx, ip, ev)
}

func (s *Service) recordSession(ctx context.Context, ip string, u *models.User, mode string, eventType, detail string) {
	s.record(ctx, ip, models.ActivityEvent{
		UserID: ptrUserID(u.ID), EventType: eventType, Mode: mode,
		Detail: map[string]any{"detail": detail},
	})
}

func endsAtFrom(now time.Time, minutes int) *time.Time {
	if minutes <= 0 {
		return nil
	}
	at := now.Add(time.Duration(minutes) * time.Minute)
	return &at
}

func unixms(t *time.Time) int64 {
	if t == nil {
		return 0
	}
	return t.UnixMilli()
}
