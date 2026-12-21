package realtime

import (
	"math/rand/v2"
	"sync"
	"time"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/store"
)

const revealSeconds = 5

type Player struct {
	User           models.User
	Ready          bool
	Online         bool
	Score          int
	CorrectCount   int
	Streak         int
	WrongStreak    int
	AnsweredCount  int
	FastWrongCount int
	TotalElapsedMS int
	FinalRank      int
	JoinedAt       time.Time
	Conn           *Client
	VoiceEnabled   bool
	VoiceMode      string
	VoiceSlot      int
}

type matchQuestion struct {
	Question     models.Question
	Options      [4]string
	CorrectIndex int
	CorrectText  string
	Explanation  string
	Mode         string
}

type answerSubmission struct {
	Index     *int
	Text      string
	ElapsedMS int
	At        time.Time
}

type gameState struct {
	MatchID       string
	Questions     []matchQuestion
	Index         int
	Phase         string // question | reveal
	StartedAt     time.Time
	QuestionStart time.Time
	Deadline      time.Time
	Answers       map[int64]answerSubmission
	AnswerResults []AnswerResult
	Records       []store.MatchAnswerRecord
	Generation    int
	FinishQueued  bool
	Seconds       int
	EndsAt        time.Time
	Extreme       bool
}

type Room struct {
	hub        *Hub
	code       string
	mu         sync.Mutex
	hostID     int64
	status     string // waiting | playing
	cfg        RoomConfig
	players    []*Player
	createdAt  time.Time
	lastActive time.Time
	game       *gameState
	closed     bool
}

func newRoom(hub *Hub, code string, cfg RoomConfig, host *Client) *Room {
	now := time.Now()
	r := &Room{
		hub: hub, code: code, hostID: host.user.ID, status: "waiting",
		cfg: cfg, createdAt: now, lastActive: now,
	}
	r.players = []*Player{{
		User: host.user, Ready: true, Online: true, JoinedAt: now,
		Conn: host, VoiceMode: "p2p",
	}}
	r.syncSlotsLocked()
	return r
}

func (r *Room) playerSnapshot() []*Player {
	r.mu.Lock()
	defer r.mu.Unlock()
	return append([]*Player(nil), r.players...)
}

func (r *Room) playerCount() int {
	r.mu.Lock()
	defer r.mu.Unlock()
	return len(r.players)
}

func (r *Room) canJoin() bool {
	r.mu.Lock()
	defer r.mu.Unlock()
	return !r.closed && r.status == "waiting" && len(r.players) < r.cfg.MaxPlayers
}

func (r *Room) join(c *Client) error {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.closed {
		return errString("房间已关闭")
	}
	for _, p := range r.players {
		if p.User.ID == c.user.ID {
			p.Conn = c
			p.Online = true
			r.lastActive = time.Now()
			return nil
		}
	}
	if r.status != "waiting" {
		return errString("对局已经开始了")
	}
	if len(r.players) >= r.cfg.MaxPlayers {
		return errString("房间已满")
	}
	r.players = append(r.players, &Player{
		User: c.user, Online: true, JoinedAt: time.Now(), Conn: c, VoiceMode: "p2p",
	})
	r.syncSlotsLocked()
	r.lastActive = time.Now()
	return nil
}

func (r *Room) attach(c *Client) {
	r.mu.Lock()
	var player *Player
	for _, p := range r.players {
		if p.User.ID == c.user.ID {
			player = p
			break
		}
	}
	if player == nil {
		r.mu.Unlock()
		c.setRoomCode("")
		c.SendJSON(TypeRoomState, map[string]any{"room": nil})
		return
	}
	player.Conn = c
	player.Online = true
	r.lastActive = time.Now()
	view := r.viewForLocked(c.user.ID)
	voice := r.voiceRosterLocked()
	r.mu.Unlock()
	c.SendJSON(TypeRoomState, map[string]any{"room": view})
	c.SendJSON(TypeVoiceRoster, voice)
	r.broadcastState()
	r.broadcastVoiceRoster()
}

func (r *Room) detach(c *Client) {
	r.mu.Lock()
	var player *Player
	for _, p := range r.players {
		if p.User.ID == c.user.ID && p.Conn == c {
			player = p
			break
		}
	}
	if player == nil {
		r.mu.Unlock()
		return
	}
	player.Conn = nil
	player.Online = false
	player.VoiceEnabled = false
	player.VoiceMode = "p2p"
	r.lastActive = time.Now()
	voice := r.voiceRosterLocked()
	r.mu.Unlock()
	r.broadcastState()
	r.broadcastPayload(TypeVoiceRoster, voice)
}

// removePlayer 在等待阶段移除玩家；返回房间是否已空。
func (r *Room) removePlayer(userID int64) bool {
	r.mu.Lock()
	defer r.mu.Unlock()
	for i, p := range r.players {
		if p.User.ID == userID {
			r.players = append(r.players[:i], r.players[i+1:]...)
			break
		}
	}
	if len(r.players) == 0 {
		r.closed = true
		return true
	}
	if r.hostID == userID {
		r.hostID = r.players[0].User.ID
		r.players[0].Ready = true
	}
	r.syncSlotsLocked()
	r.lastActive = time.Now()
	return false
}

func (r *Room) setReady(userID int64, ready bool) error {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.status != "waiting" {
		return errString("当前不能准备")
	}
	p := r.findPlayerLocked(userID)
	if p == nil {
		return errString("你不在房间里")
	}
	p.Ready = ready
	r.lastActive = time.Now()
	return nil
}

func (r *Room) updateConfig(userID int64, cfg RoomConfig) error {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.status != "waiting" {
		return errString("对局进行中不能修改设置")
	}
	if userID != r.hostID {
		return errString("只有房主可以修改设置")
	}
	r.cfg = cfg
	r.lastActive = time.Now()
	return nil
}

func (r *Room) broadcastState() {
	r.mu.Lock()
	if r.closed {
		r.mu.Unlock()
		return
	}
	type target struct {
		client *Client
		view   RoomView
	}
	targets := make([]target, 0, len(r.players))
	for _, p := range r.players {
		if p.Conn != nil {
			targets = append(targets, target{client: p.Conn, view: r.viewForLocked(p.User.ID)})
		}
	}
	r.mu.Unlock()
	for _, t := range targets {
		t.client.SendJSON(TypeRoomState, map[string]any{"room": t.view})
	}
}

func (r *Room) sendState(c *Client) {
	r.mu.Lock()
	view := r.viewForLocked(c.user.ID)
	r.mu.Unlock()
	c.SendJSON(TypeRoomState, map[string]any{"room": view})
}

func (r *Room) broadcastQuestion() {
	r.mu.Lock()
	g := r.game
	if g == nil || g.Index >= len(g.Questions) {
		r.mu.Unlock()
		return
	}
	mq := g.Questions[g.Index]
	qv := QuestionView{
		ID: mq.Question.ID, Index: g.Index + 1, Total: len(g.Questions),
		QType: mq.Question.QType, WorkTitle: mq.Question.WorkTitle,
		Prompt: mq.Question.Question, Options: mq.Options, Mode: mq.Mode,
		Figure: mq.Question.Figure, OptionFigures: mq.Question.OptionFigures,
		HideChoiceText: mq.Question.HideChoiceText,
		Difficulty:     mq.Question.Difficulty, Deadline: g.Deadline.UnixMilli(),
		Duration: g.Seconds,
	}
	if mq.Mode == "input" {
		qv.Options = [4]string{}
	}
	recipients := r.connsLocked()
	r.mu.Unlock()
	data := mustEnvelope(TypeQuestion, QuestionEvent{Question: qv, ServerNow: nowMS()})
	for _, c := range recipients {
		c.SendRaw(data)
	}
}

func (r *Room) broadcastJSON(msgType string, payload any) {
	r.broadcastPayload(msgType, payload)
}

func (r *Room) broadcastPayload(msgType string, payload any) {
	r.mu.Lock()
	recipients := r.connsLocked()
	r.mu.Unlock()
	data := mustEnvelope(msgType, payload)
	for _, c := range recipients {
		c.SendRaw(data)
	}
}

func (r *Room) broadcastSystem(text string) {
	r.broadcastJSON(TypeChatMessage, ChatMessage{
		Nickname: "系统", Content: text, Time: nowMS(), System: true,
	})
}

func (r *Room) connsLocked() []*Client {
	out := make([]*Client, 0, len(r.players))
	for _, p := range r.players {
		if p.Conn != nil {
			out = append(out, p.Conn)
		}
	}
	return out
}

func (r *Room) summary() RoomSummary {
	r.mu.Lock()
	defer r.mu.Unlock()
	hostName := "未知"
	for _, p := range r.players {
		if p.User.ID == r.hostID {
			hostName = p.User.Nickname
		}
	}
	return RoomSummary{
		Code: r.code, HostName: hostName, PlayerCount: len(r.players),
		MaxPlayers: r.cfg.MaxPlayers, Rounds: r.cfg.Rounds,
		Status: r.status, CreatedAt: r.createdAt.UnixMilli(),
	}
}

func (r *Room) shouldCleanup(now time.Time) bool {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.closed {
		return true
	}
	if len(r.players) == 0 {
		return true
	}
	allOffline := true
	for _, p := range r.players {
		if p.Online {
			allOffline = false
			break
		}
	}
	return allOffline && now.Sub(r.lastActive) > 10*time.Minute
}

func (r *Room) closeRoom() {
	r.mu.Lock()
	r.closed = true
	conns := r.connsLocked()
	r.mu.Unlock()
	for _, c := range conns {
		c.setRoomCode("")
		c.SendJSON(TypeError, ErrorPayload{Code: "room_closed", Message: "房间因长时间无人活动已关闭"})
		c.SendJSON(TypeRoomState, map[string]any{"room": nil})
	}
}

func (r *Room) playerIDs() []int64 {
	r.mu.Lock()
	defer r.mu.Unlock()
	out := make([]int64, 0, len(r.players))
	for _, p := range r.players {
		out = append(out, p.User.ID)
	}
	return out
}

func (r *Room) findPlayerLocked(userID int64) *Player {
	for _, p := range r.players {
		if p.User.ID == userID {
			return p
		}
	}
	return nil
}

func (r *Room) syncSlotsLocked() {
	for i, p := range r.players {
		p.VoiceSlot = i
	}
}

func maxInt(a, b int) int {
	if a > b {
		return a
	}
	return b
}

func minInt(a, b int) int {
	if a < b {
		return a
	}
	return b
}

func randomInt(n int) int {
	if n <= 0 {
		return 0
	}
	return rand.IntN(n)
}
