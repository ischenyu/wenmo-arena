package auth

import (
	"testing"
	"time"
)

func TestPasswordHash(t *testing.T) {
	hash, err := HashPassword("Wenmo@2026")
	if err != nil {
		t.Fatal(err)
	}
	if !CheckPassword(hash, "Wenmo@2026") {
		t.Fatal("correct password rejected")
	}
	if CheckPassword(hash, "wrong-password") {
		t.Fatal("wrong password accepted")
	}
}

func TestTokenPurposes(t *testing.T) {
	svc := New("01234567890123456789012345678901", time.Hour, time.Minute)
	access, _, err := svc.IssueAccessToken(7, "alice", "player")
	if err != nil {
		t.Fatal(err)
	}
	claims, err := svc.ParseAccessToken(access)
	if err != nil {
		t.Fatal(err)
	}
	if claims.UserID != 7 || claims.Username != "alice" {
		t.Fatalf("unexpected claims: %#v", claims)
	}
	if _, err := svc.ParseWSTicket(access); err == nil {
		t.Fatal("access token should not be accepted as ws ticket")
	}

	ticket, _, err := svc.IssueWSTicket(7, "alice", "player")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := svc.ParseWSTicket(ticket); err != nil {
		t.Fatalf("ws ticket rejected: %v", err)
	}
	if _, err := svc.ParseAccessToken(ticket); err == nil {
		t.Fatal("ws ticket should not be accepted as access token")
	}
}

func TestValidation(t *testing.T) {
	if err := ValidateUsername("ab"); err == nil {
		t.Fatal("short username accepted")
	}
	if err := ValidateUsername("alice_01"); err != nil {
		t.Fatal(err)
	}
	if err := ValidatePassword("short"); err == nil {
		t.Fatal("short password accepted")
	}
	if err := ValidateNickname("语文"); err != nil {
		t.Fatal(err)
	}
}
