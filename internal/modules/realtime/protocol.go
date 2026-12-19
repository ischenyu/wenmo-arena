package realtime

import (
	"encoding/json"
	"time"

	"wenmo-arena/internal/models"
)

// 客户端 → 服务端消息类型
const (
	TypePing        = "ping"
	TypeCreateRoom  = "create_room"
	TypeJoinRoom    = "join_room"
	TypeQuickMatch  = "quick_match"
	TypeLeaveRoom   = "leave_room"
	TypeReady       = "ready"
	TypeUpdateRoom  = "update_room"
	TypeStartGame   = "start_game"
	TypeAnswer      = "answer"
	TypeChat        = "chat"
	TypeRoomList    = "room_list"
	TypeSync        = "sync"
	TypeModeRequest = "mode_request"

	TypeVoiceJoin   = "voice_join"
	TypeVoiceLeave  = "voice_leave"
	TypeVoiceMode   = "voice_mode"
	TypeVoiceSignal = "voice_signal"
)

// 服务端 → 客户端消息类型
const (
	TypeConnected    = "connected"
	TypePong         = "pong"
	TypeError        = "error"
	TypeToast        = "toast"
	TypeOnlineCount  = "online_count"
	TypeRoomState    = "room_state"
	TypeRoomListData = "room_list_data"
	TypeGameStart    = "game_start"
	TypeQuestion     = "question"
	TypeAnswerAck    = "answer_ack"
	TypeAnswerStatus = "answer_status"
	TypeQuestionOver = "question_result"
	TypeGameOver     = "game_over"
	TypeChatMessage  = "chat_message"
	TypeVoiceRoster  = "voice_roster"
	TypeVoiceSignalR = "voice_signal"
	TypeModeResult   = "mode_result"
)

type Envelope struct {
	Type    string          `json:"type"`
	Payload json.RawMessage `json:"payload,omitempty"`
	TS      int64           `json:"ts,omitempty"`
}

type ErrorPayload struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

type ConnectedPayload struct {
	User      models.User `json:"user"`
	RoomCode  string      `json:"roomCode,omitempty"`
	ServerNow int64       `json:"serverNow"`
}

type PongPayload struct {
	ClientTS int64 `json:"clientTs"`
	ServerTS int64 `json:"serverTs"`
	Online   int   `json:"online"`
}

type RoomConfig struct {
	MaxPlayers         int      `json:"maxPlayers"`
	Rounds             int      `json:"rounds"`
	SecondsPerQuestion int      `json:"secondsPerQuestion"`
	Mode               string   `json:"mode"`
	DurationMinutes    int      `json:"durationMinutes"`
	Subject            string   `json:"subject"`
	MaxLevel           int      `json:"maxLevel"`
	WorkIDs            []int64  `json:"workIds"`
	QTypes             []string `json:"qtypes"`
	Difficulty         []int    `json:"difficulty"`
}

type PlayerView struct {
	UserID       int64  `json:"userId"`
	Username     string `json:"username"`
	Nickname     string `json:"nickname"`
	Avatar       string `json:"avatar"`
	IPLocation   string `json:"ipLocation,omitempty"`
	IsGuest      bool   `json:"isGuest,omitempty"`
	Ready        bool   `json:"ready"`
	Online       bool   `json:"online"`
	Host         bool   `json:"host"`
	Score        int    `json:"score"`
	CorrectCount int    `json:"correctCount"`
	Rank         int    `json:"rank,omitempty"`
	Streak       int    `json:"streak"`
	VoiceEnabled bool   `json:"voiceEnabled"`
	VoiceMode    string `json:"voiceMode"`
	VoiceSlot    int    `json:"voiceSlot"`
}

type RoomView struct {
	Code      string       `json:"code"`
	HostID    int64        `json:"hostId"`
	Status    string       `json:"status"`
	Config    RoomConfig   `json:"config"`
	Players   []PlayerView `json:"players"`
	MyID      int64        `json:"myId"`
	CreatedAt int64        `json:"createdAt"`
	Game      *GameView    `json:"game,omitempty"`
}

type RoomSummary struct {
	Code        string `json:"code"`
	HostName    string `json:"hostName"`
	PlayerCount int    `json:"playerCount"`
	MaxPlayers  int    `json:"maxPlayers"`
	Rounds      int    `json:"rounds"`
	Status      string `json:"status"`
	CreatedAt   int64  `json:"createdAt"`
}

type RoomListPayload struct {
	Rooms []RoomSummary `json:"rooms"`
}

type GameView struct {
	MatchID         string        `json:"matchId"`
	Phase           string        `json:"phase"`
	Index           int           `json:"index"`
	Total           int           `json:"total"`
	StartedAt       int64         `json:"startedAt"`
	Deadline        int64         `json:"deadline,omitempty"`
	ServerNow       int64         `json:"serverNow"`
	Question        *QuestionView `json:"question,omitempty"`
	Reveal          *RevealView   `json:"reveal,omitempty"`
	MyAnswer        *AnswerView   `json:"myAnswer,omitempty"`
	AnsweredIDs     []int64       `json:"answeredIds"`
	Scores          []PlayerView  `json:"scores"`
	Seconds         int           `json:"secondsPerQuestion"`
	Mode            string        `json:"mode,omitempty"`
	DurationSeconds int           `json:"durationSeconds,omitempty"`
	EndsAt          int64         `json:"endsAt,omitempty"`
	TimeLeftMs      int64         `json:"timeLeftMs,omitempty"`
}

type QuestionView struct {
	ID             int64     `json:"id"`
	Index          int       `json:"index"`
	Total          int       `json:"total"`
	QType          string    `json:"qtype"`
	WorkTitle      string    `json:"workTitle"`
	Prompt         string    `json:"question"`
	Options        [4]string `json:"options"`
	Figure         string    `json:"figure,omitempty"`
	OptionFigures  []string  `json:"optionFigures,omitempty"`
	HideChoiceText bool      `json:"hideChoiceText,omitempty"`
	Mode           string    `json:"mode"`
	Difficulty     int       `json:"difficulty"`
	Deadline       int64     `json:"deadline"`
	Duration       int       `json:"duration"`
}

type AnswerView struct {
	Index       *int   `json:"index,omitempty"`
	Text        string `json:"text"`
	SubmittedAt int64  `json:"submittedAt"`
}

type AnswerResult struct {
	UserID      int64  `json:"userId"`
	Nickname    string `json:"nickname"`
	Avatar      string `json:"avatar"`
	Index       *int   `json:"index,omitempty"`
	AnswerText  string `json:"answerText"`
	Correct     bool   `json:"correct"`
	Points      int    `json:"points"`
	ElapsedMS   int    `json:"elapsedMs"`
	SpeedBonus  int    `json:"speedBonus"`
	StreakBonus int    `json:"streakBonus"`
}

type RevealView struct {
	CorrectIndex *int           `json:"correctIndex,omitempty"`
	CorrectText  string         `json:"correctText"`
	Explanation  string         `json:"explanation"`
	Answers      []AnswerResult `json:"answers"`
	NextAt       int64          `json:"nextAt"`
}

type QuestionEvent struct {
	Question  QuestionView `json:"question"`
	ServerNow int64        `json:"serverNow"`
}

type AnswerStatusPayload struct {
	AnsweredIDs []int64 `json:"answeredIds"`
	Answered    int     `json:"answered"`
	Total       int     `json:"total"`
}

type AnswerAckPayload struct {
	Accepted  bool  `json:"accepted"`
	ServerNow int64 `json:"serverNow"`
}

type QuestionResultPayload struct {
	Index  int          `json:"index"`
	Reveal RevealView   `json:"reveal"`
	Scores []PlayerView `json:"scores"`
}

type Standing struct {
	Rank         int    `json:"rank"`
	UserID       int64  `json:"userId"`
	Nickname     string `json:"nickname"`
	Avatar       string `json:"avatar"`
	Score        int    `json:"score"`
	CorrectCount int    `json:"correctCount"`
	Streak       int    `json:"streak"`
}

type GameOverPayload struct {
	MatchID       string     `json:"matchId"`
	Standings     []Standing `json:"standings"`
	QuestionCount int        `json:"questionCount"`
	StartedAt     int64      `json:"startedAt"`
	EndedAt       int64      `json:"endedAt"`
	Winners       []int64    `json:"winners"`
}

type ChatRequest struct {
	Content string `json:"content"`
}

type ChatMessage struct {
	UserID     int64  `json:"userId"`
	Nickname   string `json:"nickname"`
	Avatar     string `json:"avatar"`
	IPLocation string `json:"ipLocation,omitempty"`
	IsGuest    bool   `json:"isGuest,omitempty"`
	Content    string `json:"content"`
	Time       int64  `json:"time"`
	System     bool   `json:"system,omitempty"`
}

type VoiceRoster struct {
	Participants []VoiceParticipant `json:"participants"`
	Relay        bool               `json:"relay"`
	ServerNow    int64              `json:"serverNow"`
}

type VoiceParticipant struct {
	UserID   int64  `json:"userId"`
	Nickname string `json:"nickname"`
	Slot     int    `json:"slot"`
	Mode     string `json:"mode"`
	Muted    bool   `json:"muted"`
}

type VoiceModeRequest struct {
	Mode string `json:"mode"`
}

type VoiceSignalRequest struct {
	Target int64           `json:"target"`
	Data   json.RawMessage `json:"data"`
}

type VoiceSignalEvent struct {
	From int64           `json:"from"`
	Data json.RawMessage `json:"data"`
}

type ToastPayload struct {
	Level   string `json:"level"`
	Message string `json:"message"`
}

type createRoomRequest struct {
	MaxPlayers         int      `json:"maxPlayers"`
	Rounds             int      `json:"rounds"`
	SecondsPerQuestion int      `json:"secondsPerQuestion"`
	Mode               string   `json:"mode"`
	DurationMinutes    int      `json:"durationMinutes"`
	Subject            string   `json:"subject"`
	MaxLevel           int      `json:"maxLevel"`
	WorkIDs            []int64  `json:"workIds"`
	QTypes             []string `json:"qtypes"`
	Difficulty         []int    `json:"difficulty"`
}

type joinRoomRequest struct {
	Code string `json:"code"`
}

type readyRequest struct {
	Ready bool `json:"ready"`
}

type answerRequest struct {
	Index *int   `json:"index"`
	Text  string `json:"text"`
}

func nowMS() int64 { return time.Now().UnixMilli() }

// ModeRequestPayload is the authenticated REST-free transport for solo
// practice and face-to-face matches. The action names mirror the HTTP routes.
type ModeRequestPayload struct {
	RequestID        string   `json:"requestId"`
	Action           string   `json:"action"`
	SessionID        string   `json:"sessionId,omitempty"`
	MatchID          string   `json:"matchId,omitempty"`
	Mode             string   `json:"mode,omitempty"`
	DurationMinutes  int      `json:"durationMinutes,omitempty"`
	Rounds           int      `json:"rounds,omitempty"`
	Subject          string   `json:"subject,omitempty"`
	MaxLevel         int      `json:"maxLevel,omitempty"`
	WorkIDs          []int64  `json:"workIds,omitempty"`
	QTypes           []string `json:"qtypes,omitempty"`
	Difficulty       []int    `json:"difficulty,omitempty"`
	OpponentUsername string   `json:"opponentUsername,omitempty"`
	OpponentPassword string   `json:"opponentPassword,omitempty"`
	OpponentNickname string   `json:"opponentNickname,omitempty"`
	GuestToken       string   `json:"guestToken,omitempty"`
	QuestionID       int64    `json:"questionId,omitempty"`
	Index            *int     `json:"index,omitempty"`
	Text             string   `json:"text,omitempty"`
}

type ModeResultPayload struct {
	RequestID string `json:"requestId"`
	OK        bool   `json:"ok"`
	Data      any    `json:"data,omitempty"`
	Error     string `json:"error,omitempty"`
}
