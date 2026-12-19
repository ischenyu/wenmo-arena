// Package buildinfo carries git metadata injected at build time.
// Use scripts/git_build_info.py to generate the -ldflags values.
package buildinfo

import (
	"encoding/base64"
	"encoding/json"
	"strings"
)

var (
	Commit         = "unknown"
	CommitShort    = "unknown"
	CommitDate     = ""
	ReleasesBase64 = ""
)

type Release struct {
	Hash    string `json:"hash"`
	Short   string `json:"short"`
	Date    string `json:"date"`
	Subject string `json:"subject"`
	Body    string `json:"body,omitempty"`
}

func Releases() []Release {
	if strings.TrimSpace(ReleasesBase64) == "" {
		return []Release{}
	}
	raw, err := base64.StdEncoding.DecodeString(strings.TrimSpace(ReleasesBase64))
	if err != nil {
		return []Release{}
	}
	var out []Release
	if err := json.Unmarshal(raw, &out); err != nil {
		return []Release{}
	}
	if out == nil {
		return []Release{}
	}
	for i := range out {
		out[i].Body = strings.TrimSpace(out[i].Body)
	}
	return out
}
