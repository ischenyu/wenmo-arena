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
