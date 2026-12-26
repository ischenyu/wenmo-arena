package oauth

import (
	"crypto/sha256"
	"encoding/hex"
	"strings"
	"unicode/utf8"
)

// Username converts the provider's preferred username into the game's
// 3-24 character lowercase username format. Any collision is resolved by the
// store, which appends a numeric suffix before inserting a new account.
func Username(preferred, issuer, subject string) string {
	preferred = strings.ToLower(strings.TrimSpace(preferred))
	var b strings.Builder
	for _, r := range preferred {
		switch {
		case r >= 'a' && r <= 'z', r >= '0' && r <= '9', r == '_':
			b.WriteRune(r)
		default:
			b.WriteByte('_')
		}
	}
	name := b.String()
	if len(name) > 24 {
		name = name[:24]
	}
	if strings.Trim(name, "_") == "" {
		return fallbackUsername(issuer, subject)
	}
	for len(name) < 3 {
		name += "_"
	}
	return name
}

// Nickname prefers the provider display name, then nickname/username/email.
// The result always satisfies the game's 2-24 rune nickname rule.
func Nickname(values ...string) string {
	for _, value := range values {
		value = strings.TrimSpace(value)
		if value == "" {
			continue
		}
		runes := []rune(value)
		if len(runes) > 24 {
			runes = runes[:24]
		}
		value = strings.TrimSpace(string(runes))
		if utf8.RuneCountInString(value) < 2 {
			value += "玩家"
		}
		if utf8.RuneCountInString(value) >= 2 {
			return value
		}
	}
	return "OAuth 用户"
}

func fallbackUsername(issuer, subject string) string {
	sum := sha256.Sum256([]byte(issuer + "\x00" + subject))
	return "oauth_" + hex.EncodeToString(sum[:6])
}
