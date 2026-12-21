package models

import "time"

// PracticeAnswer is stored as the value of practice_sessions.answers keyed by question ID.
type PracticeAnswer struct {
	QuestionID int64  `json:"questionId"`
	Index      *int   `json:"index,omitempty"`
	Text       string `json:"text,omitempty"`
	Correct    bool   `json:"correct"`
	Points     int    `json:"points"`
	ElapsedMS  int    `json:"elapsedMs,omitempty"`
}

type PracticeSession struct {
	ID                string
	UserID            int64
	QuestionIDs       []int64
	Answers           map[string]PracticeAnswer
	Score             int
	CorrectCount      int
	StartedAt         time.Time
	FinishedAt        *time.Time
	Mode              string
	DurationSeconds   int
	EndsAt            *time.Time
	Config            map[string]any
	QuestionStartedAt *time.Time
	WrongCount        int
	AvgElapsedMS      int
	FastWrongCount    int
	Eligible          bool
}

type FaceAnswer struct {
	QuestionID int64  `json:"questionId"`
	UserID     int64  `json:"userId"`
	Index      *int   `json:"index,omitempty"`
	Text       string `json:"text,omitempty"`
	Correct    bool   `json:"correct"`
	Points     int    `json:"points"`
	ElapsedMS  int    `json:"elapsedMs,omitempty"`
}

type FaceMatch struct {
	ID                     string
	HostUserID             int64
	GuestUserID            int64
	GuestToken             string
	QuestionIDs            []int64
	Assignments            []int64
	Answers                []FaceAnswer
	HostScore              int
	GuestScore             int
	HostCorrect            int
	GuestCorrect           int
	CurrentIndex           int
	Status                 string
	StartedAt              time.Time
	FinishedAt             *time.Time
	HostQuestionStartedAt  *time.Time
	GuestQuestionStartedAt *time.Time
	Mode                   string
	DurationSeconds        int
	EndsAt                 *time.Time
	Config                 map[string]any
}
