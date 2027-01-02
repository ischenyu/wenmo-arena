package clientlog

import (
	"strings"
	"testing"
	"time"
)

func TestNormalizeReportDefaultsAndTruncates(t *testing.T) {
	now := time.Date(2027, 1, 2, 12, 0, 0, 0, time.UTC)
	req := reportRequest{
		Message:    "  java.lang.IllegalStateException: boom  ",
		StackTrace: strings.Repeat("x", maxStackChars+50),
		Level:      "FATAL",
		Context:    map[string]any{"locale": "zh-CN"},
		OccurredAt: "2027-01-02T11:59:00Z",
	}
	got, err := normalizeReport(req, now)
	if err != nil {
		t.Fatalf("normalizeReport error: %v", err)
	}
	if got.Platform != "android" || got.Kind != "exception" {
		t.Fatalf("unexpected defaults: %+v", got)
	}
	if got.Level != "fatal" {
		t.Fatalf("level = %q", got.Level)
	}
	if got.Message != "java.lang.IllegalStateException: boom" {
		t.Fatalf("message = %q", got.Message)
	}
	if n := len([]rune(got.StackTrace)); n != maxStackChars {
		t.Fatalf("stack length = %d", n)
	}
	if got.Context["locale"] != "zh-CN" {
		t.Fatalf("context = %+v", got.Context)
	}
	if !got.OccurredAt.Equal(time.Date(2027, 1, 2, 11, 59, 0, 0, time.UTC)) {
		t.Fatalf("occurredAt = %v", got.OccurredAt)
	}
}

func TestNormalizeReportRejectsEmptyAndClampsFuture(t *testing.T) {
	now := time.Date(2027, 1, 2, 12, 0, 0, 0, time.UTC)
	if _, err := normalizeReport(reportRequest{}, now); err == nil {
		t.Fatal("expected error for empty report")
	}
	got, err := normalizeReport(reportRequest{
		Level:      "unknown",
		StackTrace: "first line\nsecond line",
		OccurredAt: "2030-01-01T00:00:00Z",
	}, now)
	if err != nil {
		t.Fatalf("normalizeReport error: %v", err)
	}
	if got.Level != "error" {
		t.Fatalf("level = %q", got.Level)
	}
	if got.Message != "first line" {
		t.Fatalf("fallback message = %q", got.Message)
	}
	if !got.OccurredAt.Equal(now) {
		t.Fatalf("future time not clamped: %v", got.OccurredAt)
	}
}

func TestNormalizeReportTruncatesOversizedContext(t *testing.T) {
	now := time.Now()
	got, err := normalizeReport(reportRequest{
		Message: "boom",
		Context: map[string]any{"blob": strings.Repeat("a", maxContextBytes+1)},
	}, now)
	if err != nil {
		t.Fatalf("normalizeReport error: %v", err)
	}
	if got.Context["truncated"] != true {
		t.Fatalf("expected truncated flag, got %+v", got.Context)
	}
}
