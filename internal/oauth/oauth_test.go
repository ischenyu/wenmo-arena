package oauth

import (
	"strings"
	"testing"
	"time"
)

func TestStateRoundTripAndTamper(t *testing.T) {
	state, err := NewState("/room/ABCDEF", 5*time.Minute)
	if err != nil {
		t.Fatal(err)
	}
	encoded, err := state.Encode("01234567890123456789012345678901")
	if err != nil {
		t.Fatal(err)
	}
	decoded, err := DecodeState("01234567890123456789012345678901", encoded)
	if err != nil {
		t.Fatalf("decode state: %v", err)
	}
	if decoded.State != state.State || decoded.Verifier != state.Verifier ||
		decoded.Nonce != state.Nonce || decoded.Redirect != "/room/ABCDEF" {
		t.Fatalf("decoded state mismatch: %#v", decoded)
	}
	if _, err := DecodeState("another-secret-that-is-long-enough", encoded); err == nil {
		t.Fatal("state signed with a different secret was accepted")
	}
	if _, err := DecodeState("01234567890123456789012345678901", encoded+"x"); err == nil {
		t.Fatal("tampered state was accepted")
	}
}

func TestStateExpires(t *testing.T) {
	state, err := NewState("/", -time.Second)
	if err != nil {
		t.Fatal(err)
	}
	encoded, err := state.Encode("01234567890123456789012345678901")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := DecodeState("01234567890123456789012345678901", encoded); err == nil {
		t.Fatal("expired state was accepted")
	}
}

func TestSafeRedirect(t *testing.T) {
	cases := map[string]string{
		"":                       "/",
		"/profile":               "/profile",
		"/room/ABCDEF?x=1":       "/room/ABCDEF?x=1",
		"//evil.example":         "/",
		"https://evil.example":   "/",
		"/\\evil.example":        "/",
		"/login":                 "/",
		"/oauth/callback":        "/",
		"/profile\r\nSet-Cookie": "/",
	}
	for input, want := range cases {
		if got := SafeRedirect(input); got != want {
			t.Errorf("SafeRedirect(%q)=%q want %q", input, got, want)
		}
	}
}

func TestUsernameAndNickname(t *testing.T) {
	if got := Username("Alice-01", "https://auth.example", "sub"); got != "alice_01" {
		t.Fatalf("Username = %q", got)
	}
	if got := Username("a", "https://auth.example", "sub"); len(got) != 3 {
		t.Fatalf("short username = %q", got)
	}
	if got := Username(strings.Repeat("x", 40), "https://auth.example", "sub"); len(got) != 24 {
		t.Fatalf("long username length = %d", len(got))
	}
	fallback := Username("", "https://auth.example", "sub")
	if !strings.HasPrefix(fallback, "oauth_") || len(fallback) != 18 {
		t.Fatalf("fallback username = %q", fallback)
	}
	if got := Nickname("A"); got != "A玩家" {
		t.Fatalf("short nickname = %q", got)
	}
	if got := Nickname("", "张三"); got != "张三" {
		t.Fatalf("nickname fallback = %q", got)
	}
	if got := Nickname(strings.Repeat("长", 30)); len([]rune(got)) != 24 {
		t.Fatalf("long nickname length = %d", len([]rune(got)))
	}
}
