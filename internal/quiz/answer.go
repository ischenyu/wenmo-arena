// Package quiz contains answer normalization and scoring rules shared by
// online rooms, solo practice and face-to-face matches.
package quiz

import (
	"math/big"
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
	givenNum, givenIsNum := parseNumber(given)
	candidates := []string{answer}
	if accept != "" {
		candidates = append(candidates, strings.FieldsFunc(accept, func(r rune) bool {
			return r == '\n' || r == '|' || r == '；' || r == ';'
		})...)
	}
	for _, c := range candidates {
		// 数值题先按有理数比较，兼容 0.5 / 1/2、1.50 / 1.5。
		// 只有双方都能解析成数值时才直接返回，避免把 15 和 1.5 误判为相等。
		if value, ok := parseNumber(c); ok && givenIsNum {
			if givenNum.Cmp(value) == 0 {
				return true
			}
			continue
		}
		if Normalize(c) == g {
			return true
		}
	}
	return false
}

func parseNumber(raw string) (*big.Rat, bool) {
	raw = strings.TrimSpace(raw)
	var b strings.Builder
	for _, r := range raw {
		switch {
		case r >= '０' && r <= '９':
			b.WriteRune('0' + (r - '０'))
		case r == '．':
			b.WriteByte('.')
		case r == '／':
			b.WriteByte('/')
		case r == '－':
			b.WriteByte('-')
		case unicode.IsSpace(r):
			continue
		default:
			b.WriteRune(r)
		}
	}
	value, ok := new(big.Rat).SetString(b.String())
	return value, ok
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
