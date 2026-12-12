package realtime

import (
	"context"
	"fmt"
	"log"
	"math/rand/v2"
	"sort"
	"strings"
	"sync"
	"time"

	"github.com/google/uuid"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/quiz"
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

func (r *Room) start(userID int64) error {
	r.mu.Lock()
	if r.status != "waiting" {
		r.mu.Unlock()
		return errString("对局已经开始")
	}
	if userID != r.hostID {
		r.mu.Unlock()
		return errString("只有房主可以开始对局")
	}
	if len(r.players) < r.hub.cfg.GameMinPlayers {
		r.mu.Unlock()
		return errString("至少需要两名玩家")
	}
	for _, p := range r.players {
		if !p.Online {
			r.mu.Unlock()
			return errString(p.User.Nickname + " 已离线，请等待重连")
		}
		if !p.Ready {
			r.mu.Unlock()
			return errString(p.User.Nickname + " 尚未准备")
		}
	}
	cfg := r.cfg
	r.mu.Unlock()

	ctx, cancel := context.WithTimeout(context.Background(), 12*time.Second)
	defer cancel()
	questions, err := r.hub.store.PickQuestions(ctx, models.QuestionFilter{
		Subject: cfg.Subject, MaxLevel: cfg.MaxLevel,
		WorkIDs: cfg.WorkIDs, QTypes: cfg.QTypes, Difficult: cfg.Difficulty,
		Status: "published", Limit: cfg.Rounds,
	})
	if err != nil {
		return errString("题库读取失败，请稍后重试")
	}
	if len(questions) == 0 {
		return errString("筛选条件下没有可用题目，请调整设置")
	}

	r.mu.Lock()
	if r.status != "waiting" || r.hostID != userID {
		r.mu.Unlock()
		return errString("房间状态已变化，请重试")
	}
	if len(r.players) < r.hub.cfg.GameMinPlayers {
		r.mu.Unlock()
		return errString("玩家人数不足")
	}
	for _, p := range r.players {
		if !p.Online {
			r.mu.Unlock()
			return errString(p.User.Nickname + " 已离线，请等待重连")
		}
		if !p.Ready {
			r.mu.Unlock()
			return errString(p.User.Nickname + " 尚未准备")
		}
	}
	r.status = "playing"
	r.game = &gameState{
		MatchID: uuid.NewString(), Questions: prepareQuestions(questions),
		Phase: "question", StartedAt: time.Now(), Answers: map[int64]answerSubmission{},
		Seconds: cfg.SecondsPerQuestion, Generation: 1,
	}
	for _, p := range r.players {
		p.Score = 0
		p.CorrectCount = 0
		p.Streak = 0
		p.TotalElapsedMS = 0
		p.FinalRank = 0
		p.Ready = false
	}
	r.lastActive = time.Now()
	r.beginQuestionLocked()
	gameView := r.gameViewLocked(r.hostID)
	r.mu.Unlock()

	r.broadcastJSON(TypeGameStart, map[string]any{"game": gameView, "serverNow": nowMS()})
	r.broadcastState()
	r.broadcastQuestion()
	return nil
}

func prepareQuestions(items []models.Question) []matchQuestion {
	out := make([]matchQuestion, 0, len(items))
	for _, q := range items {
		mq := matchQuestion{
			Question: q, Options: q.Options, Mode: q.Mode,
			CorrectText: q.AnswerText, Explanation: q.Explanation,
		}
		if q.Mode == "choice" && q.AnswerIndex != nil {
			order := []int{0, 1, 2, 3}
			rand.Shuffle(len(order), func(i, j int) { order[i], order[j] = order[j], order[i] })
			mq.CorrectIndex = -1
			for display, original := range order {
				mq.Options[display] = q.Options[original]
				if original == *q.AnswerIndex {
					mq.CorrectIndex = display
					mq.CorrectText = q.Options[original]
				}
			}
			if mq.CorrectText == "" {
				mq.CorrectText = q.Options[*q.AnswerIndex]
			}
		} else {
			mq.Mode = "input"
			mq.Options = [4]string{}
			if mq.CorrectText == "" {
				mq.CorrectText = q.AnswerText
			}
		}
		if mq.Explanation == "" {
			mq.Explanation = "暂无解析，可结合教材上下文理解。"
		}
		out = append(out, mq)
	}
	return out
}

func (r *Room) beginQuestionLocked() {
	g := r.game
	if g == nil {
		return
	}
	g.Phase = "question"
	g.QuestionStart = time.Now()
	g.Deadline = g.QuestionStart.Add(time.Duration(g.Seconds) * time.Second)
	g.Answers = map[int64]answerSubmission{}
	g.AnswerResults = nil
	g.FinishQueued = false
	g.Generation++
	gen := g.Generation
	seconds := g.Seconds
	time.AfterFunc(time.Duration(seconds)*time.Second, func() { r.finishQuestion(gen) })
}

func (r *Room) submitAnswer(userID int64, req answerRequest) error {
	r.mu.Lock()
	if r.status != "playing" || r.game == nil || r.game.Phase != "question" {
		r.mu.Unlock()
		return errString("当前不在答题阶段")
	}
	p := r.findPlayerLocked(userID)
	if p == nil {
		r.mu.Unlock()
		return errString("你不在本局游戏中")
	}
	if _, exists := r.game.Answers[userID]; exists {
		r.mu.Unlock()
		return errString("本题已经作答")
	}
	g := r.game
	mq := g.Questions[g.Index]
	if mq.Mode == "choice" {
		if req.Index == nil || *req.Index < 0 || *req.Index > 3 {
			r.mu.Unlock()
			return errString("请选择一个选项")
		}
	} else {
		req.Text = strings.TrimSpace(req.Text)
		if req.Text == "" {
			r.mu.Unlock()
			return errString("请输入答案")
		}
		if len([]rune(req.Text)) > 120 {
			r.mu.Unlock()
			return errString("答案过长")
		}
		req.Index = nil
	}
	elapsed := int(time.Since(g.QuestionStart).Milliseconds())
	if elapsed < 0 {
		elapsed = 0
	}
	if elapsed > g.Seconds*1000 {
		elapsed = g.Seconds * 1000
	}
	g.Answers[userID] = answerSubmission{Index: req.Index, Text: req.Text, ElapsedMS: elapsed, At: time.Now()}
	r.lastActive = time.Now()
	answered := make([]int64, 0, len(g.Answers))
	for id := range g.Answers {
		answered = append(answered, id)
	}
	total := len(r.players)
	gen := g.Generation
	if len(g.Answers) >= total && !g.FinishQueued {
		g.FinishQueued = true
		time.AfterFunc(650*time.Millisecond, func() { r.finishQuestion(gen) })
	}
	r.mu.Unlock()
	r.broadcastPayload(TypeAnswerStatus, AnswerStatusPayload{
		AnsweredIDs: answered, Answered: len(answered), Total: total,
	})
	return nil
}

func (r *Room) finishQuestion(gen int) {
	r.mu.Lock()
	g := r.game
	if r.status != "playing" || g == nil || g.Phase != "question" || g.Generation != gen {
		r.mu.Unlock()
		return
	}
	mq := g.Questions[g.Index]
	now := time.Now()
	results := make([]AnswerResult, 0, len(r.players))
	durationMS := g.Seconds * 1000
	for _, p := range r.players {
		sub, ok := g.Answers[p.User.ID]
		res := AnswerResult{
			UserID: p.User.ID, Nickname: p.User.Nickname, Avatar: p.User.Avatar,
			Correct: false, Points: 0,
		}
		if ok {
			res.Index = sub.Index
			res.AnswerText = sub.Text
			if mq.Mode == "choice" && sub.Index != nil && *sub.Index >= 0 && *sub.Index <= 3 {
				res.AnswerText = mq.Options[*sub.Index]
			}
			res.ElapsedMS = sub.ElapsedMS
			correct := false
			if mq.Mode == "choice" {
				correct = sub.Index != nil && *sub.Index == mq.CorrectIndex
			} else {
				correct = quiz.MatchAnswer(sub.Text, mq.Question.AnswerText, mq.Question.AnswerAccept)
			}
			res.Correct = correct
			if correct {
				points, speed, streakBonus := quiz.Score(mq.Question.Difficulty, sub.ElapsedMS, durationMS, p.Streak)
				res.SpeedBonus = speed
				res.StreakBonus = streakBonus
				res.Points = points
				p.Score += points
				p.CorrectCount++
				p.Streak++
			} else {
				p.Streak = 0
			}
			p.TotalElapsedMS += sub.ElapsedMS
			g.Records = append(g.Records, store.MatchAnswerRecord{
				UserID: p.User.ID, QuestionID: mq.Question.ID, Answer: res.AnswerText,
				Correct: correct, ElapsedMS: sub.ElapsedMS, Points: res.Points,
			})
		} else {
			p.Streak = 0
			res.ElapsedMS = durationMS
		}
		results = append(results, res)
	}
	g.AnswerResults = results
	g.Phase = "reveal"
	nextAt := now.Add(revealSeconds * time.Second)
	g.Deadline = nextAt
	g.Generation++
	nextGen := g.Generation
	reveal := RevealView{
		CorrectText: mq.CorrectText, Explanation: mq.Explanation,
		Answers: results, NextAt: nextAt.UnixMilli(),
	}
	if mq.Mode == "choice" {
		idx := mq.CorrectIndex
		reveal.CorrectIndex = &idx
	}
	scores := r.playerViewsLocked()
	index := g.Index + 1
	r.mu.Unlock()

	r.broadcastJSON(TypeQuestionOver, QuestionResultPayload{Index: index, Reveal: reveal, Scores: scores})
	r.broadcastState()
	time.AfterFunc(revealSeconds*time.Second, func() { r.nextQuestion(nextGen) })
}

func (r *Room) nextQuestion(gen int) {
	r.mu.Lock()
	g := r.game
	if r.status != "playing" || g == nil || g.Phase != "reveal" || g.Generation != gen {
		r.mu.Unlock()
		return
	}
	if g.Index+1 >= len(g.Questions) {
		r.mu.Unlock()
		r.finishGame()
		return
	}
	g.Index++
	r.beginQuestionLocked()
	r.lastActive = time.Now()
	r.mu.Unlock()
	r.broadcastState()
	r.broadcastQuestion()
}

func (r *Room) finishGame() {
	r.mu.Lock()
	g := r.game
	if r.status != "playing" || g == nil {
		r.mu.Unlock()
		return
	}
	order := append([]*Player(nil), r.players...)
	sort.SliceStable(order, func(i, j int) bool {
		if order[i].Score != order[j].Score {
			return order[i].Score > order[j].Score
		}
		if order[i].CorrectCount != order[j].CorrectCount {
			return order[i].CorrectCount > order[j].CorrectCount
		}
		if order[i].TotalElapsedMS != order[j].TotalElapsedMS {
			return order[i].TotalElapsedMS < order[j].TotalElapsedMS
		}
		return order[i].JoinedAt.Before(order[j].JoinedAt)
	})
	standings := make([]Standing, 0, len(order))
	players := make([]store.MatchPlayerResult, 0, len(order))
	winnerID := order[0].User.ID
	winners := []int64{winnerID}
	for i, p := range order {
		p.FinalRank = i + 1
		standings = append(standings, Standing{
			Rank: i + 1, UserID: p.User.ID, Nickname: p.User.Nickname, Avatar: p.User.Avatar,
			Score: p.Score, CorrectCount: p.CorrectCount, Streak: p.Streak,
		})
		players = append(players, store.MatchPlayerResult{
			UserID: p.User.ID, Score: p.Score, CorrectCount: p.CorrectCount,
			Rank: i + 1, Won: p.User.ID == winnerID,
		})
	}
	payload := GameOverPayload{
		MatchID: g.MatchID, Standings: standings, QuestionCount: len(g.Questions),
		StartedAt: g.StartedAt.UnixMilli(), EndedAt: nowMS(), Winners: winners,
	}
	guestMatch := false
	for _, p := range r.players {
		if p.User.IsGuest {
			guestMatch = true
			break
		}
	}
	record := store.MatchRecord{
		ID: g.MatchID, RoomCode: r.code, HostUserID: r.hostID,
		QuestionCount: len(g.Questions), SecondsPerQuestion: g.Seconds,
		Config: r.cfg, StartedAt: g.StartedAt, EndedAt: time.Now(),
		Players: players, Answers: g.Records,
	}
	// 异常答题速度：短时间内连续秒答且正确率极高，视为脚本行为并封禁。
	for _, p := range r.players {
		if p.User.IsGuest {
			continue
		}
		fast, correct, totalMS := 0, 0, 0
		for _, rec := range g.Records {
			if rec.UserID != p.User.ID || !rec.Correct {
				continue
			}
			correct++
			totalMS += rec.ElapsedMS
			if rec.ElapsedMS < 220 {
				fast++
			}
		}
		if fast >= 5 || (correct >= 6 && totalMS/correct < 400) {
			userID := p.User.ID
			detail := fmt.Sprintf("fast=%d correct=%d avg=%dms", fast, correct, totalMS/maxInt(correct, 1))
			go func() {
				ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
				defer cancel()
				_ = r.hub.store.DisableUser(ctx, userID, "答题速度异常，疑似脚本")
				_ = r.hub.store.RecordSecurityEvent(ctx, &userID, "cheat_speed", detail, "")
			}()
		}
	}
	r.status = "waiting"
	r.game = nil
	for _, p := range r.players {
		p.Ready = false
	}
	r.players[0].Ready = false
	r.lastActive = time.Now()
	r.mu.Unlock()

	if !guestMatch {
		go func() {
			ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
			defer cancel()
			if err := r.hub.store.RecordMatch(ctx, record); err != nil {
				log.Printf("persist match %s: %v", record.ID, err)
			}
		}()
	}
	r.broadcastJSON(TypeGameOver, payload)
	r.broadcastState()
	r.broadcastSystem("本局结束，辛苦啦！")
	r.hub.broadcastRoomList()
}

func (r *Room) viewForLocked(userID int64) RoomView {
	return RoomView{
		Code: r.code, HostID: r.hostID, Status: r.status, Config: r.cfg,
		Players: r.playerViewsLocked(), MyID: userID, CreatedAt: r.createdAt.UnixMilli(),
		Game: r.gameViewLocked(userID),
	}
}

func (r *Room) playerViewsLocked() []PlayerView {
	out := make([]PlayerView, 0, len(r.players))
	for i, p := range r.players {
		location := p.User.IPLocation
		if r.hub.geo != nil {
			location = r.hub.geo.Lookup(p.User.LastIP)
		}
		out = append(out, PlayerView{
			UserID: p.User.ID, Username: p.User.Username, Nickname: p.User.Nickname,
			Avatar: p.User.Avatar, IPLocation: location, IsGuest: p.User.IsGuest,
			Ready: p.Ready, Online: p.Online,
			Host: p.User.ID == r.hostID, Score: p.Score, CorrectCount: p.CorrectCount,
			Rank: p.FinalRank, Streak: p.Streak, VoiceEnabled: p.VoiceEnabled,
			VoiceMode: p.VoiceMode, VoiceSlot: i,
		})
	}
	return out
}

func (r *Room) gameViewLocked(userID int64) *GameView {
	g := r.game
	if g == nil {
		return nil
	}
	index := g.Index
	if g.Phase == "reveal" && index < len(g.Questions) {
		index = g.Index
	}
	if index >= len(g.Questions) {
		return nil
	}
	mq := g.Questions[index]
	qv := &QuestionView{
		ID: mq.Question.ID, Index: g.Index + 1, Total: len(g.Questions),
		QType: mq.Question.QType, WorkTitle: mq.Question.WorkTitle,
		Prompt: mq.Question.Question, Options: mq.Options, Mode: mq.Mode,
		Difficulty: mq.Question.Difficulty, Deadline: g.Deadline.UnixMilli(),
		Duration: g.Seconds,
	}
	if mq.Mode == "input" {
		qv.Options = [4]string{}
	}
	view := &GameView{
		MatchID: g.MatchID, Phase: g.Phase, Index: g.Index + 1, Total: len(g.Questions),
		StartedAt: g.StartedAt.UnixMilli(), Deadline: g.Deadline.UnixMilli(),
		ServerNow: nowMS(), Question: qv, Scores: r.playerViewsLocked(),
		Seconds: g.Seconds,
	}
	ids := make([]int64, 0, len(g.Answers))
	for id := range g.Answers {
		ids = append(ids, id)
	}
	sort.Slice(ids, func(i, j int) bool { return ids[i] < ids[j] })
	view.AnsweredIDs = ids
	if sub, ok := g.Answers[userID]; ok {
		view.MyAnswer = &AnswerView{
			Index: sub.Index, Text: sub.Text, SubmittedAt: sub.At.UnixMilli(),
		}
	}
	if g.Phase == "reveal" {
		reveal := RevealView{
			CorrectText: mq.CorrectText, Explanation: mq.Explanation,
			Answers: g.AnswerResults, NextAt: g.Deadline.UnixMilli(),
		}
		if mq.Mode == "choice" {
			idx := mq.CorrectIndex
			reveal.CorrectIndex = &idx
		}
		view.Reveal = &reveal
	}
	return view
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
		Difficulty: mq.Question.Difficulty, Deadline: g.Deadline.UnixMilli(),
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
