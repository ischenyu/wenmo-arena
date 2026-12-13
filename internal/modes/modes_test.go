package modes

import (
	"testing"

	"wenmo-arena/internal/models"
)

func TestAnswerChoiceAndInput(t *testing.T) {
	idx := 2
	choice := models.Question{
		Mode: "choice", Options: [4]string{"甲", "乙", "丙", "丁"}, AnswerIndex: &idx,
	}
	correct, correctIndex, correctText, selectedText, msg := Answer(choice, &idx, "")
	if msg != "" || !correct || correctIndex == nil || *correctIndex != 2 || correctText != "丙" || selectedText != "丙" {
		t.Fatalf("choice result = %v %v %q %q %q", correct, correctIndex, correctText, selectedText, msg)
	}

	input := models.Question{Mode: "input", AnswerText: "春风又绿江南岸"}
	correct, _, correctText, selectedText, msg = Answer(input, nil, " 春风又绿江南岸 ")
	if msg != "" || !correct || correctText != "春风又绿江南岸" || selectedText != "春风又绿江南岸" {
		t.Fatalf("input result = %v %q %q %q", correct, correctText, selectedText, msg)
	}

	if _, _, _, _, msg := Answer(input, nil, "  "); msg == "" {
		t.Fatal("empty input should be rejected")
	}
}
