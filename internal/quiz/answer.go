// Package quiz contains answer normalization and scoring rules shared by
// online rooms, solo practice and face-to-face matches.
package quiz

import (
	"strings"
	"unicode"
)

// Normalize removes whitespace and punctuation and lowercases the answer.
// It intentionally keeps CJK characters and letters intact.
func Normalize(s string) string {
	s = strings.ToLower(strings.TrimSpace(s))
	return strings.Map(func(r rune) rune {
		if unicode.IsSpace(r) || unicode.IsPunct(r) || unicode.IsSymbol(r) {
			return -1
		}
		return r
	}, s)
}

// MatchAnswer reports whether given equals the reference answer or one of the
// accepted alternatives. Alternatives are separated by newline, |, ； or ;.
func MatchAnswer(given, answer, accept string) bool {
	g := Normalize(given)
	if g == "" {
		return false
	}
	candidates := []string{answer}
	if accept != "" {
		candidates = append(candidates, strings.FieldsFunc(accept, func(r rune) bool {
			return r == '\n' || r == '|' || r == '；' || r == ';'
		})...)
	}
	for _, c := range candidates {
		if Normalize(c) == g {
			return true
		}
	}
	return false
}

// BasePoints is the score for one correct answer without speed/streak bonus.
func BasePoints(difficulty int) int {
	if difficulty < 1 {
		difficulty = 1
	}
	if difficulty > 3 {
		difficulty = 3
	}
	return 100 + difficulty*10
}

// SpeedBonus reproduces the room scoring speed component (0-45).
func SpeedBonus(elapsedMS, durationMS int) int {
	if durationMS <= 0 {
		durationMS = 20000
	}
	if elapsedMS < 0 {
		elapsedMS = 0
	}
	ratio := 1.0 - float64(elapsedMS)/float64(durationMS)
	if ratio < 0 {
		ratio = 0
	}
	return int(ratio*45 + 0.5)
}

// Score returns points using the exact online-room formula. streak is the
// current consecutive correct count (capped at 4), matching room behavior.
func Score(difficulty, elapsedMS, durationMS, streak int) (points, speed, streakBonus int) {
	speed = SpeedBonus(elapsedMS, durationMS)
	if streak > 4 {
		streak = 4
	}
	if streak < 0 {
		streak = 0
	}
	streakBonus = streak * 10
	points = 100 + speed + difficulty*10 + streakBonus
	return
}
