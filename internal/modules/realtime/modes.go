package realtime

import (
	"context"
	"net/http"
	"time"

	"wenmo-arena/internal/gameplay"
	"wenmo-arena/internal/modes"
)

func (h *Hub) handleModeRequest(c *Client, req ModeRequestPayload) {
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	var data map[string]any
	var err error
	switch req.Action {
	case "practice_start":
		data, err = h.modes.StartPractice(ctx, &c.user, gameplay.ModeRequest{
			FilterRequest: modes.FilterRequest{
				Rounds: req.Rounds, Subject: req.Subject, MaxLevel: req.MaxLevel,
				WorkIDs: req.WorkIDs, QTypes: req.QTypes, Difficulty: req.Difficulty,
			},
			Mode: req.Mode, DurationMinutes: req.DurationMinutes,
		}, c.ip)
	case "practice_answer":
		data, err = h.modes.AnswerPractice(ctx, &c.user, req.SessionID, struct {
			QuestionID int64  `json:"questionId"`
			Index      *int   `json:"index"`
			Text       string `json:"text"`
		}{QuestionID: req.QuestionID, Index: req.Index, Text: req.Text}, c.ip)
	case "practice_get":
		data, err = h.modes.GetPractice(ctx, &c.user, req.SessionID, c.ip)
	case "face_start_local":
		data, err = h.modes.StartFaceLocal(ctx, &c.user, gameplay.FaceLocalRequest{
			OpponentNickname: req.OpponentNickname,
			ModeRequest: gameplay.ModeRequest{
				FilterRequest: modes.FilterRequest{
					Rounds: req.Rounds, Subject: req.Subject, MaxLevel: req.MaxLevel,
					WorkIDs: req.WorkIDs, QTypes: req.QTypes, Difficulty: req.Difficulty,
				},
				Mode: req.Mode, DurationMinutes: req.DurationMinutes,
			},
		}, c.ip)
	case "face_start_online":
		data, err = h.modes.StartFaceOnline(ctx, &c.user, gameplay.FaceOnlineRequest{
			OpponentUsername: req.OpponentUsername,
			OpponentPassword: req.OpponentPassword,
			ModeRequest: gameplay.ModeRequest{
				FilterRequest: modes.FilterRequest{
					Rounds: req.Rounds, Subject: req.Subject, MaxLevel: req.MaxLevel,
					WorkIDs: req.WorkIDs, QTypes: req.QTypes, Difficulty: req.Difficulty,
				},
				Mode: req.Mode, DurationMinutes: req.DurationMinutes,
			},
		}, c.ip)
	case "face_answer":
		data, err = h.modes.AnswerFace(ctx, &c.user, req.MatchID, gameplay.FaceAnswerRequest{
			GuestToken: req.GuestToken, QuestionID: req.QuestionID, Index: req.Index, Text: req.Text,
		}, c.ip)
	case "face_ready":
		data, err = h.modes.ReadyFace(ctx, c.user.ID, req.MatchID, req.GuestToken, c.ip)
	case "face_get":
		data, err = h.modes.GetFace(ctx, c.user.ID, req.MatchID, c.ip)
	default:
		c.SendJSON(TypeModeResult, ModeResultPayload{RequestID: req.RequestID, Error: "未知的模式动作"})
		return
	}
	if err != nil {
		msg := err.Error()
		if re, ok := err.(*gameplay.RequestError); ok && re.Status == http.StatusUnauthorized {
			msg = re.Msg
		}
		c.SendJSON(TypeModeResult, ModeResultPayload{RequestID: req.RequestID, Error: msg})
		return
	}
	c.SendJSON(TypeModeResult, ModeResultPayload{RequestID: req.RequestID, OK: true, Data: data})
}
