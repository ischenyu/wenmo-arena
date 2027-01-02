package models

import "time"

// ClientErrorLog 记录客户端上报的崩溃与错误日志。
type ClientErrorLog struct {
	ID          int64          `json:"id"`
	UserID      *int64         `json:"userId,omitempty"`
	Username    string         `json:"username,omitempty"`
	Nickname    string         `json:"nickname,omitempty"`
	DeviceID    string         `json:"deviceId"`
	Platform    string         `json:"platform"`
	AppVersion  string         `json:"appVersion"`
	OSVersion   string         `json:"osVersion"`
	DeviceModel string         `json:"deviceModel"`
	Level       string         `json:"level"`
	Kind        string         `json:"kind"`
	Message     string         `json:"message"`
	StackTrace  string         `json:"stackTrace,omitempty"`
	Context     map[string]any `json:"context,omitempty"`
	IP          string         `json:"ip,omitempty"`
	IPLocation  string         `json:"ipLocation,omitempty"`
	OccurredAt  time.Time      `json:"occurredAt"`
	CreatedAt   time.Time      `json:"createdAt"`
}

// ClientErrorLogFilter 管理端日志查询条件。
type ClientErrorLogFilter struct {
	Page     int
	PageSize int
	Level    string
	Platform string
	Search   string
	Days     int
}

// ClientErrorLogPage 管理端分页结果。
type ClientErrorLogPage struct {
	Items    []ClientErrorLog `json:"items"`
	Total    int64            `json:"total"`
	Last24H  int64            `json:"last24h"`
	Page     int              `json:"page"`
	PageSize int              `json:"pageSize"`
}
