// Package iploc 提供离线 IP 属地查询。
//
// 数据库使用 ip2region v4 xdb，可在启动后由服务自行下载并定期更新。
// 下载或加载失败时所有查询都返回空字符串，前端据此隐藏 IP 属地，
// 不影响登录、答题、房间等任何其他功能。
package iploc

import (
	"context"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/lionsoul2014/ip2region/binding/golang/xdb"
)

const maxDBBytes = 64 << 20

type Config struct {
	Enabled bool
	Path    string
	URLs    []string
	MaxAge  time.Duration
}

type Service struct {
	cfg    Config
	client *http.Client

	mu       sync.RWMutex
	searcher *xdb.Searcher

	retryMu     sync.Mutex
	failures    int
	lastAttempt time.Time
}

func New(cfg Config) *Service {
	if cfg.MaxAge <= 0 {
		cfg.MaxAge = 7 * 24 * time.Hour
	}
	s := &Service{
		cfg: cfg,
		client: &http.Client{
			Timeout: 3 * time.Minute,
		},
	}
	if !cfg.Enabled || strings.TrimSpace(cfg.Path) == "" {
		return s
	}
	if err := s.loadFile(); err != nil {
		log.Printf("IP 属地数据库尚未就绪（不影响其他功能）: %v", err)
	}
	return s
}

// Start 立即尝试加载/更新数据库，并在后台按需重试、定期更新。
func (s *Service) Start(ctx context.Context) {
	if !s.cfg.Enabled || strings.TrimSpace(s.cfg.Path) == "" {
		return
	}
	go s.run(ctx)
}

func (s *Service) Enabled() bool { return s.cfg.Enabled }

// Lookup 返回适合展示的 IP 属地。数据库不可用、IP 非法或属于内网时返回空。
func (s *Service) Lookup(raw string) (location string) {
	if !s.cfg.Enabled {
		return ""
	}
	ip := net.ParseIP(strings.TrimSpace(raw))
	if ip == nil || !publicIP(ip) {
		return ""
	}
	v4 := ip.To4()
	if v4 == nil {
		// 当前使用 ip2region v4 库；IPv6 请求不展示属地，但不影响使用。
		return ""
	}
	s.mu.RLock()
	searcher := s.searcher
	s.mu.RUnlock()
	if searcher == nil {
		return ""
	}
	defer func() {
		if recover() != nil {
			location = ""
		}
	}()
	region, err := searcher.Search([]byte(v4))
	if err != nil {
		return ""
	}
	return NormalizeRegion(region)
}

func (s *Service) run(ctx context.Context) {
	s.refresh(ctx)
	ticker := time.NewTicker(5 * time.Minute)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			s.refresh(ctx)
		}
	}
}

func (s *Service) refresh(ctx context.Context) {
	if s.hasFreshDB() {
		return
	}
	// 本地已有可用数据库时先加载；即使后续下载失败也能继续使用旧库。
	if s.searcher == nil {
		if err := s.loadFile(); err == nil && s.hasFreshDB() {
			return
		}
	}
	if !s.retryDue() {
		return
	}
	s.markAttempt()
	err := s.download(ctx)
	if err != nil {
		s.markFailure()
		log.Printf("IP 属地数据库更新失败，属地暂不显示（不影响其他功能）: %v", err)
		return
	}
	s.markSuccess()
}

func (s *Service) hasFreshDB() bool {
	s.mu.RLock()
	loaded := s.searcher != nil
	s.mu.RUnlock()
	if !loaded {
		return false
	}
	info, err := os.Stat(s.cfg.Path)
	if err != nil {
		return false
	}
	return time.Since(info.ModTime()) <= s.cfg.MaxAge
}

func (s *Service) retryDue() bool {
	s.retryMu.Lock()
	defer s.retryMu.Unlock()
	if s.lastAttempt.IsZero() {
		return true
	}
	return time.Since(s.lastAttempt) >= s.retryDelayLocked()
}

func (s *Service) retryDelayLocked() time.Duration {
	delay := 15 * time.Minute
	for i := 0; i < s.failures && delay < 6*time.Hour; i++ {
		delay *= 2
	}
	if delay > 6*time.Hour {
		delay = 6 * time.Hour
	}
	return delay
}

func (s *Service) markAttempt() {
	s.retryMu.Lock()
	s.lastAttempt = time.Now()
	s.retryMu.Unlock()
}

func (s *Service) markFailure() {
	s.retryMu.Lock()
	s.failures++
	if s.failures > 12 {
		s.failures = 12
	}
	s.retryMu.Unlock()
}

func (s *Service) markSuccess() {
	s.retryMu.Lock()
	s.failures = 0
	s.retryMu.Unlock()
}

func (s *Service) loadFile() error {
	searcher, err := buildSearcher(s.cfg.Path)
	if err != nil {
		return err
	}
	s.swap(searcher)
	log.Printf("IP 属地数据库已加载: %s", s.cfg.Path)
	return nil
}

func (s *Service) download(ctx context.Context) error {
	if len(s.cfg.URLs) == 0 {
		return fmt.Errorf("未配置 IP 数据库下载地址")
	}
	if err := os.MkdirAll(filepath.Dir(s.cfg.Path), 0o755); err != nil {
		return fmt.Errorf("创建数据库目录: %w", err)
	}
	var lastErr error
	for _, source := range s.cfg.URLs {
		source = strings.TrimSpace(source)
		if source == "" {
			continue
		}
		searcher, err := s.downloadOne(ctx, source)
		if err != nil {
			lastErr = fmt.Errorf("%s: %w", source, err)
			continue
		}
		s.swap(searcher)
		log.Printf("IP 属地数据库已更新: %s", source)
		return nil
	}
	if lastErr == nil {
		lastErr = fmt.Errorf("没有可用的下载地址")
	}
	return lastErr
}

func (s *Service) downloadOne(ctx context.Context, source string) (*xdb.Searcher, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, source, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", "wenmo-arena/1.0 (+https://github.com/lionsoul2014/ip2region)")
	resp, err := s.client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	if resp.ContentLength > maxDBBytes {
		return nil, fmt.Errorf("数据库文件过大: %d bytes", resp.ContentLength)
	}
	dir := filepath.Dir(s.cfg.Path)
	tmp, err := os.CreateTemp(dir, ".ip2region-*.tmp")
	if err != nil {
		return nil, fmt.Errorf("创建临时文件: %w", err)
	}
	tmpName := tmp.Name()
	cleanup := func() {
		_ = tmp.Close()
		_ = os.Remove(tmpName)
	}
	n, err := io.Copy(tmp, io.LimitReader(resp.Body, maxDBBytes+1))
	if err != nil {
		cleanup()
		return nil, fmt.Errorf("下载: %w", err)
	}
	if n > maxDBBytes {
		cleanup()
		return nil, fmt.Errorf("数据库文件超过 %d bytes", maxDBBytes)
	}
	if err := tmp.Sync(); err != nil {
		cleanup()
		return nil, fmt.Errorf("写入临时文件: %w", err)
	}
	if err := tmp.Close(); err != nil {
		_ = os.Remove(tmpName)
		return nil, fmt.Errorf("关闭临时文件: %w", err)
	}
	searcher, err := buildSearcher(tmpName)
	if err != nil {
		_ = os.Remove(tmpName)
		return nil, fmt.Errorf("数据库校验失败: %w", err)
	}
	if err := os.Rename(tmpName, s.cfg.Path); err != nil {
		_ = os.Remove(tmpName)
		return nil, fmt.Errorf("替换数据库: %w", err)
	}
	return searcher, nil
}

func buildSearcher(path string) (*xdb.Searcher, error) {
	info, err := os.Stat(path)
	if err != nil {
		return nil, err
	}
	if info.Size() < 524544 {
		return nil, fmt.Errorf("数据库文件过小: %d bytes", info.Size())
	}
	if info.Size() > maxDBBytes {
		return nil, fmt.Errorf("数据库文件过大: %d bytes", info.Size())
	}
	if err := xdb.VerifyFromFile(path); err != nil {
		return nil, err
	}
	content, err := xdb.LoadContentFromFile(path)
	if err != nil {
		return nil, err
	}
	return xdb.NewWithBuffer(xdb.IPv4, content)
}

func (s *Service) swap(searcher *xdb.Searcher) {
	s.mu.Lock()
	s.searcher = searcher
	s.mu.Unlock()
}

func publicIP(ip net.IP) bool {
	if ip == nil || ip.IsUnspecified() || ip.IsLoopback() ||
		ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsLinkLocalMulticast() ||
		ip.IsMulticast() {
		return false
	}
	// 100.64.0.0/10 运营商级 NAT，不属于公网属地。
	if v4 := ip.To4(); v4 != nil && v4[0] == 100 && v4[1] >= 64 && v4[1] <= 127 {
		return false
	}
	return true
}

var provinceSuffixes = []string{
	"维吾尔自治区", "壮族自治区", "回族自治区", "特别行政区", "自治区", "省", "市",
}

var countryNames = map[string]string{
	"United States":        "美国",
	"United Kingdom":       "英国",
	"Japan":                "日本",
	"South Korea":          "韩国",
	"Korea":                "韩国",
	"Singapore":            "新加坡",
	"Australia":            "澳大利亚",
	"Canada":               "加拿大",
	"Germany":              "德国",
	"France":               "法国",
	"Russia":               "俄罗斯",
	"India":                "印度",
	"Thailand":             "泰国",
	"Malaysia":             "马来西亚",
	"Philippines":          "菲律宾",
	"Vietnam":              "越南",
	"Indonesia":            "印度尼西亚",
	"New Zealand":          "新西兰",
	"Netherlands":          "荷兰",
	"Spain":                "西班牙",
	"Italy":                "意大利",
	"Brazil":               "巴西",
	"Mexico":               "墨西哥",
	"Turkey":               "土耳其",
	"United Arab Emirates": "阿联酋",
	"Saudi Arabia":         "沙特阿拉伯",
	"South Africa":         "南非",
	"Egypt":                "埃及",
	"Switzerland":          "瑞士",
	"Sweden":               "瑞典",
	"Norway":               "挪威",
	"Denmark":              "丹麦",
	"Finland":              "芬兰",
	"Poland":               "波兰",
	"Ukraine":              "乌克兰",
	"Israel":               "以色列",
	"Pakistan":             "巴基斯坦",
	"Bangladesh":           "孟加拉国",
	"Myanmar":              "缅甸",
	"Cambodia":             "柬埔寨",
	"Laos":                 "老挝",
	"Mongolia":             "蒙古",
	"Kazakhstan":           "哈萨克斯坦",
	"Ireland":              "爱尔兰",
	"Portugal":             "葡萄牙",
	"Greece":               "希腊",
	"Austria":              "奥地利",
	"Belgium":              "比利时",
	"Czechia":              "捷克",
	"Czech Republic":       "捷克",
	"Romania":              "罗马尼亚",
	"Hungary":              "匈牙利",
	"Chile":                "智利",
	"Argentina":            "阿根廷",
	"Colombia":             "哥伦比亚",
	"Peru":                 "秘鲁",
}

// NormalizeRegion 将 ip2region 的 "国家|省份|城市|ISP|国家码" 转为简洁属地：
// 国内只展示省份，海外展示国家；无法识别的数据返回空字符串由前端隐藏。
func NormalizeRegion(region string) string {
	parts := strings.Split(region, "|")
	if len(parts) < 2 {
		return ""
	}
	for i := range parts {
		parts[i] = strings.TrimSpace(parts[i])
	}
	country, province := parts[0], parts[1]
	if country == "" || country == "0" || strings.EqualFold(country, "Reserved") {
		return ""
	}
	if country == "中国" || country == "中华人民共和国" || strings.EqualFold(country, "China") {
		if province == "" || province == "0" || strings.EqualFold(province, "Reserved") {
			return "中国"
		}
		return normalizeProvince(province)
	}
	if name, ok := countryNames[country]; ok {
		return name
	}
	return country
}

func normalizeProvince(province string) string {
	province = strings.TrimSpace(province)
	if province == "" || province == "0" {
		return "中国"
	}
	for _, suffix := range provinceSuffixes {
		if strings.HasSuffix(province, suffix) {
			province = strings.TrimSuffix(province, suffix)
			break
		}
	}
	if province == "" {
		return "中国"
	}
	return province
}
