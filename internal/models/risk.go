package models

import "time"

// RiskSuspect is an account flagged by the offline/on-demand random-answer
// detector. It is an audit record only; no ban is applied automatically.
type RiskSuspect struct {
	UserID         int64      `json:"userId"`
	Username       string     `json:"username"`
	Nickname       string     `json:"nickname"`
	IsGuest        bool       `json:"isGuest,omitempty"`
	Games          int        `json:"games"`
	CorrectCount   int64      `json:"correctCount"`
	WrongCount     int64      `json:"wrongCount"`
	Accuracy       int        `json:"accuracy"`
	NetScore       int64      `json:"netScore"`
	AvgElapsedMS   int        `json:"avgElapsedMs"`
	FastWrongCount int64      `json:"fastWrongCount"`
	MarkedAt       *time.Time `json:"markedAt,omitempty"`
}

type RiskScanResult struct {
	Marked int           `json:"marked"`
	Items  []RiskSuspect `json:"items"`
}
