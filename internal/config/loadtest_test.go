package config

import "testing"

func TestLoadTestExemptions(t *testing.T) {
	cfg := &Config{
		LoadTestExemptIPs:      []string{"127.0.0.1", "10.0.0.0/24"},
		LoadTestExemptAccounts: []string{"loadtest", "42", "lt_*"},
	}
	for _, ip := range []string{"127.0.0.1", "10.0.0.8", "10.0.0.255"} {
		if !cfg.IsLoadTestExemptIP(ip) {
			t.Fatalf("expected IP %s to be exempt", ip)
		}
	}
	for _, ip := range []string{"127.0.0.2", "10.0.1.8", ""} {
		if cfg.IsLoadTestExemptIP(ip) {
			t.Fatalf("did not expect IP %s to be exempt", ip)
		}
	}
	if !cfg.IsLoadTestExemptAccount(42, "someone") {
		t.Fatal("numeric account ID should match")
	}
	if !cfg.IsLoadTestExemptAccount(7, "loadtest") {
		t.Fatal("account username should match")
	}
	if !cfg.IsLoadTestExemptAccount(8, "lt_worker_3") {
		t.Fatal("account prefix should match")
	}
	if cfg.IsLoadTestExemptAccount(9, "worker_lt_3") {
		t.Fatal("unrelated account should not match")
	}
}
