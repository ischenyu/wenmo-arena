package realtime

import (
	"sort"
	"time"
)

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
		Figure: mq.Question.Figure, OptionFigures: mq.Question.OptionFigures,
		HideChoiceText: mq.Question.HideChoiceText,
		Difficulty:     mq.Question.Difficulty, Deadline: g.Deadline.UnixMilli(),
		Duration: g.Seconds,
	}
	if mq.Mode == "input" {
		qv.Options = [4]string{}
	}
	view := &GameView{
		MatchID: g.MatchID, Phase: g.Phase, Index: g.Index + 1, Total: len(g.Questions),
		StartedAt: g.StartedAt.UnixMilli(), Deadline: g.Deadline.UnixMilli(),
		ServerNow: nowMS(), Question: qv, Scores: r.playerViewsLocked(),
		Seconds: g.Seconds, Mode: r.cfg.Mode, DurationSeconds: r.cfg.DurationMinutes * 60,
	}
	if !g.EndsAt.IsZero() {
		view.EndsAt = g.EndsAt.UnixMilli()
		left := time.Until(g.EndsAt).Milliseconds()
		if left < 0 {
			left = 0
		}
		view.TimeLeftMs = left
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
