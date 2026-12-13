package realtime

import (
	"testing"

	"wenmo-arena/internal/models"
	"wenmo-arena/internal/quiz"
)

func TestAnswerMatches(t *testing.T) {
	tests := []struct {
		name   string
		given  string
		answer string
		accept string
		want   bool
	}{
		{name: "exact", given: "争锋", answer: "争锋", want: true},
		{name: "spaces and punctuation", given: " 争 锋。", answer: "争锋", want: true},
		{name: "accepted alternative", given: "做官的滋味", answer: "世态人情", accept: "做官的滋味|世态人情", want: true},
		{name: "english case", given: "Li Bai", answer: "li bai", want: true},
		{name: "wrong", given: "山河", answer: "争锋", want: false},
		{name: "empty", given: " ", answer: "争锋", want: false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := quiz.MatchAnswer(tt.given, tt.answer, tt.accept); got != tt.want {
				t.Fatalf("quiz.MatchAnswer(%q, %q, %q) = %v, want %v", tt.given, tt.answer, tt.accept, got, tt.want)
			}
		})
	}
}

func TestPrepareQuestionsChoicePreservesAnswer(t *testing.T) {
	idx := 2
	original := models.Question{
		ID: 1, QType: "实词", Question: "“世味”的意思是？", Mode: "choice",
		Options:     [4]string{"世态人情", "世间的味道", "人情冷暖", "世道艰辛"},
		AnswerIndex: &idx, AnswerText: "人情冷暖", Explanation: "课下注释",
		Difficulty: 2,
	}
	for i := 0; i < 20; i++ {
		prepared := prepareQuestions([]models.Question{original})
		if len(prepared) != 1 {
			t.Fatal("unexpected question count")
		}
		q := prepared[0]
		if q.Mode != "choice" {
			t.Fatalf("mode = %q", q.Mode)
		}
		if q.CorrectIndex < 0 || q.CorrectIndex > 3 {
			t.Fatalf("correct index out of range: %d", q.CorrectIndex)
		}
		if got := q.Options[q.CorrectIndex]; got != "人情冷暖" {
			t.Fatalf("correct option = %q, want 人情冷暖", got)
		}
		if q.CorrectText != "人情冷暖" {
			t.Fatalf("correct text = %q", q.CorrectText)
		}
		seen := map[string]bool{}
		for _, o := range q.Options {
			seen[o] = true
		}
		if len(seen) != 4 {
			t.Fatalf("options changed during shuffle: %#v", q.Options)
		}
	}
}

func TestPrepareQuestionsInput(t *testing.T) {
	original := models.Question{
		ID: 2, QType: "情境默写", Question: "请补写", Mode: "input",
		AnswerText: "长风破浪会有时", AnswerAccept: "长风破浪会有时\n直挂云帆济沧海",
	}
	prepared := prepareQuestions([]models.Question{original})
	if len(prepared) != 1 {
		t.Fatal("unexpected question count")
	}
	q := prepared[0]
	if q.Mode != "input" {
		t.Fatalf("mode = %q, want input", q.Mode)
	}
	if q.Options != [4]string{} {
		t.Fatalf("input options should be empty, got %#v", q.Options)
	}
	if q.CorrectText != "长风破浪会有时" {
		t.Fatalf("correct text = %q", q.CorrectText)
	}
}
