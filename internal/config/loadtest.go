package config

import (
	"net"
	"strconv"
	"strings"
)

// IsLoadTestExemptIP reports whether an IP (or CIDR) was explicitly exempted
// from request-rate limits and automatic account bans during a load test.
func (c *Config) IsLoadTestExemptIP(ip string) bool {
	if c == nil {
		return false
	}
	ip = strings.TrimSpace(ip)
	if ip == "" {
		return false
	}
	parsed := net.ParseIP(ip)
	for _, entry := range c.LoadTestExemptIPs {
		entry = strings.TrimSpace(entry)
		if entry == "" {
			continue
		}
		if entry == ip {
			return true
		}
		if parsed != nil {
			if _, network, err := net.ParseCIDR(entry); err == nil && network.Contains(parsed) {
				return true
			}
		}
	}
	return false
}

// IsLoadTestExemptAccount reports whether an account ID or username matches
// the allowlist. A trailing * matches a username prefix (for example lt_*).
func (c *Config) IsLoadTestExemptAccount(userID int64, username string) bool {
	if c == nil {
		return false
	}
	username = strings.ToLower(strings.TrimSpace(username))
	id := strconv.FormatInt(userID, 10)
	for _, entry := range c.LoadTestExemptAccounts {
		entry = strings.ToLower(strings.TrimSpace(entry))
		if entry == "" {
			continue
		}
		if entry == id || entry == username {
			return true
		}
		if strings.HasSuffix(entry, "*") && strings.HasPrefix(username, strings.TrimSuffix(entry, "*")) {
			return true
		}
	}
	return false
}
