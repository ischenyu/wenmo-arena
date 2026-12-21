package store

import "testing"

func TestGameIsEligible(t *testing.T) {
	cases := []struct {
		answered, total, percent int
		want                     bool
	}{
		{5, 10, 50, true},
		{4, 10, 50, false},
		{0, 0, 50, true},
		{2, 3, 50, true},
		{1, 3, 50, false},
		{10, 10, 100, true},
	}
	for _, tc := range cases {
		if got := GameIsEligible(tc.answered, tc.total, tc.percent); got != tc.want {
			t.Errorf("GameIsEligible(%d,%d,%d)=%v want %v", tc.answered, tc.total, tc.percent, got, tc.want)
		}
	}
}
