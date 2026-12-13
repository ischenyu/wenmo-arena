// Package modes contains the question selection and answer rules shared by
// solo practice, face-to-face duels and (via the realtime module) rooms.
package modes

import (
	"strings"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/quiz"
)

type FilterRequest struct {
	Rounds     int      `json:"rounds"`
	Subject    string   `json:"subject"`
	MaxLevel   int      `json:"maxLevel"`
	WorkIDs    []int64  `json:"workIds"`
	QTypes     []string `json:"qtypes"`
	Difficulty []int    `json:"difficulty"`
}

func (r FilterRequest) Filter(limit int) models.QuestionFilter {
	return models.QuestionFilter{
		Subject: r.Subject, MaxLevel: r.MaxLevel,
		WorkIDs: r.WorkIDs, QTypes: r.QTypes, Difficult: r.Difficulty,
		Status: "published", Limit: limit,
	}
}

// QuestionMap is the client-facing shape of a question during a mode. It
// intentionally omits the correct answer.
func QuestionMap(q models.Question) map[string]any {
	return map[string]any{
		"id": q.ID, "workId": q.WorkID, "workTitle": q.WorkTitle,
		"qtype": q.QType, "question": q.Question, "options": q.Options,
		"mode": q.Mode, "difficulty": q.Difficulty,
		"figure": q.Figure, "optionFigures": q.OptionFigures, "hideChoiceText": q.HideChoiceText,
	}
}

// Answer validates and scores one answer. A non-empty errMsg means the request
// was invalid and must not be persisted.
func Answer(q models.Question, index *int, text string) (correct bool, correctIndex *int, correctText, selectedText, errMsg string) {
	if q.Mode == "choice" {
		if q.AnswerIndex == nil {
			return false, nil, "", "", "这道题暂时不能作答"
		}
		if index == nil || *index < 0 || *index > 3 {
			return false, nil, "", "", "请选择一个选项"
		}
		correct = *index == *q.AnswerIndex
		correctIndex = q.AnswerIndex
		correctText = q.Options[*q.AnswerIndex]
		selectedText = q.Options[*index]
		return
	}
	text = strings.TrimSpace(text)
	if text == "" {
		return false, nil, "", "", "请写下答案"
	}
	if len([]rune(text)) > 120 {
		return false, nil, "", "", "答案太长"
	}
	correct = quiz.MatchAnswer(text, q.AnswerText, q.AnswerAccept)
	correctText = q.AnswerText
	selectedText = text
	return
}
