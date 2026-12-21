package quiz

import "testing"

func TestMatchAnswerNumericEquivalence(t *testing.T) {
	cases := []struct {
		given, answer string
		want          bool
	}{
		{"0.5", "1/2", true},
		{"1.50", "1.5", true},
		{"15", "1.5", false},
		{"１．５", "1.5", true},
		{"春风又绿江南岸", "春风又绿江南岸。", true},
	}
	for _, tc := range cases {
		if got := MatchAnswer(tc.given, tc.answer, ""); got != tc.want {
			t.Errorf("MatchAnswer(%q, %q) = %v, want %v", tc.given, tc.answer, got, tc.want)
		}
	}
}

func TestRandomExpectationIsNonPositive(t *testing.T) {
	p := 1.0 / ChoiceOptionCount
	for difficulty := 1; difficulty <= 3; difficulty++ {
		// Using the maximum possible correct reward is the most conservative
		// upper bound for a random guesser.
		maxCorrect := float64(MaxCorrectPoints(difficulty))
		expected := p*maxCorrect + (1-p)*float64(WrongPenalty(difficulty))
		if expected > 0 {
			t.Fatalf("difficulty %d: random expectation %.3f must be <= 0", difficulty, expected)
		}
		// Fast wrong + a wrong streak can only reduce the expectation.
		fastWrong, _, _ := WrongScore(difficulty, 0, DefaultQuestionMS, 1)
		if fastWrong > WrongPenalty(difficulty) {
			t.Fatalf("difficulty %d: fast wrong penalty %d is not more negative than %d", difficulty, fastWrong, WrongPenalty(difficulty))
		}
	}
}

func TestNormalAccuracyCanStillScorePositive(t *testing.T) {
	for difficulty := 1; difficulty <= 3; difficulty++ {
		// A player who is right half the time with the base reward must remain
		// positive under the new wrong penalty.
		expected := 0.5*float64(BasePoints(difficulty)) + 0.5*float64(WrongPenalty(difficulty))
		if expected <= 0 {
			t.Fatalf("difficulty %d: 50%% accuracy expected %.2f should remain positive", difficulty, expected)
		}
	}
}

func TestFastThreshold(t *testing.T) {
	if got := FastThresholdMS(20000); got != 6666 {
		t.Fatalf("FastThresholdMS(20000) = %d, want 6666", got)
	}
	if got := FastThresholdMS(8000); got != 2666 {
		t.Fatalf("FastThresholdMS(8000) = %d, want 2666", got)
	}
}
