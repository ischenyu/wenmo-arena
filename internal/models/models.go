package models

import "time"

// User 对外暴露的用户信息，绝不包含 password_hash。
type User struct {
	ID            int64      `json:"id"`
	Username      string     `json:"username"`
	Nickname      string     `json:"nickname"`
	Role          string     `json:"role"`
	Status        string     `json:"status"`
	Avatar        string     `json:"avatar"`
	Background    string     `json:"background,omitempty"`
	LastIP        string     `json:"-"`
	IPLocation    string     `json:"ipLocation,omitempty"`
	TotalScore    int64      `json:"totalScore"`
	GamesPlayed   int        `json:"gamesPlayed"`
	Wins          int        `json:"wins"`
	CreatedAt     time.Time  `json:"createdAt"`
	LastLoginAt   *time.Time `json:"lastLoginAt,omitempty"`
	IsGuest       bool       `json:"isGuest"`
	Email         string     `json:"email,omitempty"`
	EmailVerified *time.Time `json:"emailVerifiedAt,omitempty"`
	BanReason     string     `json:"banReason,omitempty"`
	BannedAt      *time.Time `json:"bannedAt,omitempty"`
}

// UserWithSecret 仅用于认证流程，不下发到客户端。
type UserWithSecret struct {
	User
	PasswordHash string
}

// Work 是一课/一份题组。
type Work struct {
	ID            int64      `json:"id"`
	Title         string     `json:"title"`
	Subject       string     `json:"subject"`
	Book          string     `json:"book"`
	Unit          string     `json:"unit"`
	LevelRank     int        `json:"levelRank"`
	LevelName     string     `json:"levelName"`
	Description   string     `json:"description"`
	Source        string     `json:"source"`
	Status        string     `json:"status"`
	Difficulty    int        `json:"difficulty"`
	QuestionCount int        `json:"questionCount"`
	CreatedBy     *int64     `json:"createdBy,omitempty"`
	ImportedAt    time.Time  `json:"importedAt"`
	UpdatedAt     *time.Time `json:"updatedAt,omitempty"`
}

// Question 题目。Options 永远是长度为 4 的数组（A-D），
// 输入题的选项可以为空字符串。AnswerIndex 只在管理端/服务端使用。
type Question struct {
	ID             int64      `json:"id"`
	WorkID         int64      `json:"workId"`
	WorkTitle      string     `json:"workTitle,omitempty"`
	Book           string     `json:"book,omitempty"`
	Seq            *int       `json:"seq,omitempty"`
	QType          string     `json:"qtype"`
	Question       string     `json:"question"`
	Options        [4]string  `json:"options"`
	Mode           string     `json:"mode"`
	AnswerIndex    *int       `json:"answerIndex,omitempty"`
	AnswerText     string     `json:"answerText,omitempty"`
	AnswerAccept   string     `json:"answerAccept,omitempty"`
	Explanation    string     `json:"explanation,omitempty"`
	Figure         string     `json:"figure,omitempty"`
	OptionFigures  []string   `json:"optionFigures,omitempty"`
	HideChoiceText bool       `json:"hideChoiceText,omitempty"`
	Difficulty     int        `json:"difficulty"`
	Status         string     `json:"status"`
	Source         string     `json:"source"`
	CreatedBy      *int64     `json:"createdBy,omitempty"`
	ImportedAt     time.Time  `json:"importedAt"`
	UpdatedAt      *time.Time `json:"updatedAt,omitempty"`
}

// QuestionMode 判断题目使用选择还是输入作答。
func QuestionMode(options [4]string) string {
	for _, o := range options {
		if o == "" {
			return "input"
		}
	}
	return "choice"
}

type WorkFilter struct {
	Search   string
	Subject  string
	Book     string
	Unit     string
	MaxLevel int
	Status   string
	Page     int
	PageSize int
}

type QuestionFilter struct {
	WorkID     int64
	WorkIDs    []int64
	ExcludeIDs []int64
	Subject    string
	MaxLevel   int
	Search     string
	QType      string
	QTypes     []string
	Difficult  []int
	Status     string
	Page       int
	PageSize   int
	Random     bool
	Limit      int
}

type Page[T any] struct {
	Items    []T   `json:"items"`
	Total    int64 `json:"total"`
	Page     int   `json:"page"`
	PageSize int   `json:"pageSize"`
}

type BookSummary struct {
	Book          string `json:"book"`
	WorkCount     int    `json:"workCount"`
	QuestionCount int    `json:"questionCount"`
}

type SubjectLevel struct {
	Rank        int    `json:"rank"`
	Name        string `json:"name"`
	Description string `json:"description"`
}

type Subject struct {
	Code        string         `json:"code"`
	Name        string         `json:"name"`
	Description string         `json:"description"`
	Icon        string         `json:"icon"`
	Levels      []SubjectLevel `json:"levels"`
}

type LeaderboardEntry struct {
	Rank         int    `json:"rank"`
	UserID       int64  `json:"userId"`
	Nickname     string `json:"nickname"`
	Username     string `json:"username"`
	Avatar       string `json:"avatar"`
	LastIP       string `json:"-"`
	IPLocation   string `json:"ipLocation,omitempty"`
	TotalScore   int64  `json:"totalScore"`
	GamesPlayed  int    `json:"gamesPlayed"`
	Wins         int    `json:"wins"`
	WinRate      int    `json:"winRate"`
	CorrectCount int64  `json:"correctCount"`
	WrongCount   int64  `json:"wrongCount"`
	Accuracy     int    `json:"accuracy"`
	NetScore     int64  `json:"netScore"`
	RankingScore int64  `json:"rankingScore"`
}

// PublicUser 是个人主页对外展示的字段，不包含邮箱、封禁原因和原始 IP。
type PublicUser struct {
	ID          int64     `json:"id"`
	Username    string    `json:"username"`
	Nickname    string    `json:"nickname"`
	Avatar      string    `json:"avatar"`
	Background  string    `json:"background,omitempty"`
	IPLocation  string    `json:"ipLocation,omitempty"`
	TotalScore  int64     `json:"totalScore"`
	GamesPlayed int       `json:"gamesPlayed"`
	Wins        int       `json:"wins"`
	CreatedAt   time.Time `json:"createdAt"`
}

type PublicProfile struct {
	User    PublicUser     `json:"user"`
	History []MatchHistory `json:"history"`
}

type MatchHistory struct {
	ID            string    `json:"id"`
	RoomCode      string    `json:"roomCode"`
	Score         int       `json:"score"`
	Rank          int       `json:"rank"`
	CorrectCount  int       `json:"correctCount"`
	QuestionCount int       `json:"questionCount"`
	Players       int       `json:"players"`
	StartedAt     time.Time `json:"startedAt"`
	EndedAt       time.Time `json:"endedAt"`
}

type AdminStats struct {
	Users       int64 `json:"users"`
	Works       int64 `json:"works"`
	Questions   int64 `json:"questions"`
	Matches     int64 `json:"matches"`
	ActiveToday int64 `json:"activeToday"`
}
