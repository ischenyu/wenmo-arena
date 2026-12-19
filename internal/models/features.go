package models

import "time"

type Announcement struct {
	ID        int64     `json:"id"`
	Title     string    `json:"title"`
	Content   string    `json:"content"`
	Active    bool      `json:"active"`
	Pinned    bool      `json:"pinned"`
	CreatedBy *int64    `json:"createdBy,omitempty"`
	CreatedAt time.Time `json:"createdAt"`
	UpdatedAt time.Time `json:"updatedAt"`
}

type SecurityEvent struct {
	ID        int64     `json:"id"`
	UserID    *int64    `json:"userId,omitempty"`
	Kind      string    `json:"kind"`
	Detail    string    `json:"detail"`
	IP        string    `json:"ip"`
	CreatedAt time.Time `json:"createdAt"`
}

// ActivityEvent 记录玩家行为，供后台统计与监控使用。
type ActivityEvent struct {
	ID         int64          `json:"id"`
	UserID     *int64         `json:"userId,omitempty"`
	EventType  string         `json:"eventType"`
	Mode       string         `json:"mode,omitempty"`
	Subject    string         `json:"subject,omitempty"`
	QuestionID *int64         `json:"questionId,omitempty"`
	Correct    *bool          `json:"correct,omitempty"`
	Points     int            `json:"points"`
	Detail     map[string]any `json:"detail,omitempty"`
	IP         string         `json:"ip,omitempty"`
	CreatedAt  time.Time      `json:"createdAt"`
}

type ActivityOverview struct {
	TotalEvents    int64            `json:"totalEvents"`
	TodayEvents    int64            `json:"todayEvents"`
	ActiveUsers    int64            `json:"activeUsers"`
	TotalAnswers   int64            `json:"totalAnswers"`
	CorrectAnswers int64            `json:"correctAnswers"`
	TotalPoints    int64            `json:"totalPoints"`
	EventsByType   map[string]int64 `json:"eventsByType"`
	EventsByMode   map[string]int64 `json:"eventsByMode"`
}

type PlayerActivitySummary struct {
	UserID          int64      `json:"userId"`
	Username        string     `json:"username"`
	Nickname        string     `json:"nickname"`
	Avatar          string     `json:"avatar"`
	IsGuest         bool       `json:"isGuest"`
	Events          int64      `json:"events"`
	PracticeAnswers int64      `json:"practiceAnswers"`
	FaceAnswers     int64      `json:"faceAnswers"`
	RoomAnswers     int64      `json:"roomAnswers"`
	Correct         int64      `json:"correct"`
	Wrong           int64      `json:"wrong"`
	Points          int64      `json:"points"`
	LastEvent       string     `json:"lastEvent"`
	LastActiveAt    *time.Time `json:"lastActiveAt,omitempty"`
}

type PlayerActivityDetail struct {
	Summary           PlayerActivitySummary `json:"summary"`
	EventCounts       map[string]int64      `json:"eventCounts"`
	Timeline          []ActivityEvent       `json:"timeline"`
	RecentQuestionIDs []int64               `json:"recentQuestionIds"`
}
