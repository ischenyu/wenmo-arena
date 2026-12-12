package iploc

import (
	"context"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestNormalizeRegion(t *testing.T) {
	cases := map[string]string{
		"中国|江苏省|南京市|电信|CN":                                     "江苏",
		"中国|北京市|北京市|联通|CN":                                     "北京",
		"中国|内蒙古自治区|呼和浩特市|0|CN":                                 "内蒙古",
		"中国|广西壮族自治区|南宁市|0|CN":                                  "广西",
		"中国|香港特别行政区|香港|0|CN":                                   "香港",
		"中国|0|0|0|CN":                                          "中国",
		"United States|California|Mountain View|Google LLC|US": "美国",
		"Japan|Tokyo|Tokyo|0|JP":                               "日本",
		"Reserved|Reserved|Reserved|0|0":                       "",
		"0|0|0|0|0":                                            "",
		"":                                                     "",
	}
	for input, want := range cases {
		if got := NormalizeRegion(input); got != want {
			t.Errorf("NormalizeRegion(%q) = %q, want %q", input, got, want)
		}
	}
}

func TestPublicIP(t *testing.T) {
	public := []string{"114.114.114.114", "8.8.8.8"}
	for _, raw := range public {
		if !publicIP(net.ParseIP(raw)) {
			t.Errorf("publicIP(%s) = false, want true", raw)
		}
	}
	private := []string{"127.0.0.1", "10.0.0.1", "192.168.1.1", "172.16.0.1", "100.64.0.1", "::1", "fe80::1"}
	for _, raw := range private {
		if publicIP(net.ParseIP(raw)) {
			t.Errorf("publicIP(%s) = true, want false", raw)
		}
	}
}

func TestLookupWithoutDatabase(t *testing.T) {
	service := New(Config{Enabled: true, Path: t.TempDir() + "/missing.xdb"})
	if got := service.Lookup("114.114.114.114"); got != "" {
		t.Fatalf("Lookup without database = %q, want empty", got)
	}
}

func TestLookupLocalIP(t *testing.T) {
	service := New(Config{Enabled: true, Path: t.TempDir() + "/missing.xdb"})
	if got := service.Lookup("127.0.0.1"); got != "" {
		t.Fatalf("Lookup local IP = %q, want empty", got)
	}
}

func TestAutoDownloadAndLookup(t *testing.T) {
	dbPath := os.Getenv("IP2REGION_TEST_DB")
	if dbPath == "" {
		t.Skip("设置 IP2REGION_TEST_DB 后运行真实数据库测试")
	}
	data, err := os.ReadFile(dbPath)
	if err != nil {
		t.Fatal(err)
	}
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "application/octet-stream")
		_, _ = w.Write(data)
	}))
	defer server.Close()

	path := filepath.Join(t.TempDir(), "ip2region_v4.xdb")
	service := New(Config{Enabled: true, Path: path, URLs: []string{server.URL}, MaxAge: time.Hour})
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	service.Start(ctx)

	deadline := time.Now().Add(5 * time.Second)
	for time.Now().Before(deadline) {
		if got := service.Lookup("114.114.114.114"); got == "江苏" {
			return
		}
		time.Sleep(50 * time.Millisecond)
	}
	t.Fatalf("自动下载后未能查询到属地，文件是否存在: %v", path)
}
