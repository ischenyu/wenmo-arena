package realtime

import (
	"context"
	"fmt"
	"log"
	"math/rand/v2"
	"sort"
	"strings"
	"time"

	"github.com/google/uuid"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/quiz"
	"wenmo-arena/internal/store"
)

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
	limit := cfg.Rounds
	extreme := cfg.Mode == "extreme"
	if extreme {
		// 极限模式按总时长结束；预取足够多的题目，正常 10 分钟不会耗尽。
		limit = 100
	}
	questions, err := r.hub.store.PickQuestions(ctx, models.QuestionFilter{
		Subject: cfg.Subject, MaxLevel: cfg.MaxLevel,
		WorkIDs: cfg.WorkIDs, QTypes: cfg.QTypes, Difficult: cfg.Difficulty,
		Status: "published", Limit: limit,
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
	now := time.Now()
	var endsAt time.Time
	if extreme {
		endsAt = now.Add(time.Duration(cfg.DurationMinutes) * time.Minute)
	}
	r.game = &gameState{
		MatchID: uuid.NewString(), Questions: prepareQuestions(questions),
		Phase: "question", StartedAt: now, Answers: map[int64]answerSubmission{},
		Seconds: cfg.SecondsPerQuestion, Generation: 1, EndsAt: endsAt, Extreme: extreme,
	}
	for _, p := range r.players {
		p.Score = 0
		p.CorrectCount = 0
		p.Streak = 0
		p.WrongStreak = 0
		p.AnsweredCount = 0
		p.FastWrongCount = 0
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
	if g.Extreme && !g.EndsAt.IsZero() && g.EndsAt.Before(g.Deadline) {
		g.Deadline = g.EndsAt
	}
	g.Answers = map[int64]answerSubmission{}
	g.AnswerResults = nil
	g.FinishQueued = false
	g.Generation++
	gen := g.Generation
	time.AfterFunc(time.Until(g.Deadline), func() { r.finishQuestion(gen) })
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
	activityEvents := make([]models.ActivityEvent, 0, len(r.players))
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
			p.AnsweredCount++
			p.TotalElapsedMS += sub.ElapsedMS
			if correct {
				points, speed, streakBonus := quiz.Score(mq.Question.Difficulty, sub.ElapsedMS, durationMS, p.Streak)
				res.SpeedBonus = speed
				res.StreakBonus = streakBonus
				res.Points = points
				p.Score += points
				p.CorrectCount++
				p.Streak++
				p.WrongStreak = 0
			} else {
				p.Streak = 0
				p.WrongStreak++
				points, _, _ := quiz.WrongScore(mq.Question.Difficulty, sub.ElapsedMS, durationMS, p.WrongStreak)
				res.Points = points
				p.Score += points
				if sub.ElapsedMS <= quiz.FastThresholdMS(durationMS) {
					p.FastWrongCount++
				}
			}
			uid := p.User.ID
			qid := mq.Question.ID
			ok := correct
			points := res.Points
			activityEvents = append(activityEvents, models.ActivityEvent{
				UserID: &uid, EventType: "room_answer", Mode: r.cfg.Mode, Subject: r.cfg.Subject,
				QuestionID: &qid, Correct: &ok, Points: points,
			})
			g.Records = append(g.Records, store.MatchAnswerRecord{
				UserID: p.User.ID, QuestionID: mq.Question.ID, Answer: res.AnswerText,
				Correct: correct, ElapsedMS: sub.ElapsedMS, Points: res.Points,
			})
		} else {
			// 未作答按题目时长记录耗时，choice 为空，并计入错误/连错。
			p.Streak = 0
			p.WrongStreak++
			res.ElapsedMS = durationMS
			p.TotalElapsedMS += durationMS
			points, _, _ := quiz.WrongScore(mq.Question.Difficulty, durationMS, durationMS, p.WrongStreak)
			res.Points = points
			p.Score += points
			g.Records = append(g.Records, store.MatchAnswerRecord{
				UserID: p.User.ID, QuestionID: mq.Question.ID, Answer: "",
				Correct: false, ElapsedMS: durationMS, Points: points,
			})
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
	if len(activityEvents) > 0 {
		events := activityEvents
		go func() {
			ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
			defer cancel()
			for i := range events {
				events[i].IP = ""
				_ = r.hub.store.RecordActivity(ctx, events[i])
			}
		}()
	}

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
	if (g.Extreme && !g.EndsAt.IsZero() && !time.Now().Before(g.EndsAt)) || g.Index+1 >= len(g.Questions) {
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
	questionCount := len(g.Questions)
	if g.Extreme {
		questionCount = g.Index + 1
	}
	for i, p := range order {
		p.FinalRank = i + 1
		standings = append(standings, Standing{
			Rank: i + 1, UserID: p.User.ID, Nickname: p.User.Nickname, Avatar: p.User.Avatar,
			Score: p.Score, CorrectCount: p.CorrectCount, Streak: p.Streak,
		})
		wrongCount := questionCount - p.CorrectCount
		if wrongCount < 0 {
			wrongCount = 0
		}
		avgElapsed := 0
		if questionCount > 0 {
			avgElapsed = p.TotalElapsedMS / questionCount
		}
		players = append(players, store.MatchPlayerResult{
			UserID: p.User.ID, Score: p.Score, CorrectCount: p.CorrectCount,
			Rank: i + 1, Won: p.User.ID == winnerID,
			WrongCount: wrongCount, AvgElapsedMS: avgElapsed,
			FastWrongCount: p.FastWrongCount,
			Eligible:       store.GameIsEligible(p.AnsweredCount, questionCount, r.hub.cfg.GameMinAnsweredPercent),
		})
	}
	payload := GameOverPayload{
		MatchID: g.MatchID, Standings: standings, QuestionCount: questionCount,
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
		QuestionCount: questionCount, SecondsPerQuestion: g.Seconds,
		Config: r.cfg, StartedAt: g.StartedAt, EndedAt: time.Now(),
		Players: players, Answers: g.Records,
	}
	// 异常答题速度：短时间内连续秒答且正确率极高，视为脚本行为并封禁。
	for _, p := range r.players {
		if p.User.IsGuest {
			continue
		}
		if r.hub.loadTestExempt(p.User.ID, p.User.Username, p.User.LastIP) {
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
