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

// Scoring constants. All random-expected-value calculations below are based on
// these values, so keep them in one place instead of scattering magic numbers.
const (
	ChoiceOptionCount   = 4
	MaxSpeedBonus       = 45
	StreakBonusStep     = 10
	MaxStreak           = 4
	MaxStreakBonus      = MaxStreak * StreakBonusStep
	FastThresholdDiv    = 3
	FastWrongMultiplier = 2
	DefaultQuestionMS   = 20_000
)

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
		durationMS = DefaultQuestionMS
	}
	if elapsedMS < 0 {
		elapsedMS = 0
	}
	ratio := 1.0 - float64(elapsedMS)/float64(durationMS)
	if ratio < 0 {
		ratio = 0
	}
	return int(ratio*MaxSpeedBonus + 0.5)
}

// MaxCorrectPoints is the highest possible correct-answer score, including the
// maximum speed and streak bonuses. It is the conservative S_c used to derive
// the wrong-answer penalty and the random expected value.
func MaxCorrectPoints(difficulty int) int {
	return BasePoints(difficulty) + MaxSpeedBonus + MaxStreakBonus
}

// WrongPenalty returns the base penalty for a wrong choice answer. It is
// derived from MaxCorrectPoints so that, with N=ChoiceOptionCount choices,
// random guessing has expected value E = p*S_c + (1-p)*S_w <= 0 even at the
// maximum possible correct-answer bonus:
//
//	S_w = -ceil(S_c_max / (N-1))
func WrongPenalty(difficulty int) int {
	maxPoints := MaxCorrectPoints(difficulty)
	ceilDiv := (maxPoints + (ChoiceOptionCount - 2)) / (ChoiceOptionCount - 1)
	return -ceilDiv
}

// FastThresholdMS returns the server-side "fast answer" threshold for a
// question duration. It is one third of the question duration.
func FastThresholdMS(durationMS int) int {
	if durationMS <= 0 {
		durationMS = DefaultQuestionMS
	}
	threshold := durationMS / FastThresholdDiv
	if threshold < 1 {
		return 1
	}
	return threshold
}

// WrongScore returns the full penalty for one wrong answer. elapsedMS is the
// server-observed answer time and wrongStreak is the current consecutive wrong
// count including this answer. The result includes:
//   - base wrong penalty;
//   - x2 base penalty for a fast wrong answer;
//   - an extra consecutive-wrong penalty (2nd=-10, 3rd=-20, 4th+=-30),
//     capped at MaxStreak.
func WrongScore(difficulty, elapsedMS, durationMS, wrongStreak int) (points, fastPenalty, streakPenalty int) {
	base := WrongPenalty(difficulty)
	fastPenalty = base
	if elapsedMS <= FastThresholdMS(durationMS) {
		fastPenalty = base * FastWrongMultiplier
	}
	steps := wrongStreak - 1
	if steps < 0 {
		steps = 0
	}
	if steps > MaxStreak-1 {
		steps = MaxStreak - 1
	}
	streakPenalty = -steps * StreakBonusStep
	points = fastPenalty + streakPenalty
	return
}

// Score returns points using the exact online-room formula. streak is the
// current consecutive correct count (capped at 4), matching room behavior.
func Score(difficulty, elapsedMS, durationMS, streak int) (points, speed, streakBonus int) {
	speed = SpeedBonus(elapsedMS, durationMS)
	if streak > MaxStreak {
		streak = MaxStreak
	}
	if streak < 0 {
		streak = 0
	}
	streakBonus = streak * StreakBonusStep
	points = 100 + speed + difficulty*10 + streakBonus
	return
}
