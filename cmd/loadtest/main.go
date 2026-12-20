// Command loadtest is a small mixed REST + WebSocket load generator for
// Wenmo Arena. It creates temporary guest identities (or uses existing
// accounts from -accounts), exercises REST practice sessions and paired
// WebSocket rooms, and prints latency / throughput / error statistics.
package main

import (
	"bufio"
	"bytes"
	"context"
	"crypto/tls"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"math/rand/v2"
	"net/http"
	"net/url"
	"os"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

type config struct {
	baseURL      string
	mode         string
	users        int
	duration     time.Duration
	ramp         time.Duration
	subject      string
	maxLevel     int
	rounds       int
	seconds      int
	timeout      time.Duration
	accountsFile string
	insecure     bool
	jsonOut      bool
	progress     time.Duration
	failOnError  bool
}

type account struct {
	username string
	password string
}

type identity struct {
	token    string
	userID   int64
	username string
	guest    bool
}

type apiClient struct {
	base   string
	client *http.Client
	stats  *stats
}

type envelope struct {
	Type    string          `json:"type"`
	Payload json.RawMessage `json:"payload"`
}

type roomView struct {
	Code    string       `json:"code"`
	HostID  int64        `json:"hostId"`
	MyID    int64        `json:"myId"`
	Status  string       `json:"status"`
	Players []playerView `json:"players"`
}

type playerView struct {
	UserID int64 `json:"userId"`
	Ready  bool  `json:"ready"`
	Host   bool  `json:"host"`
}

type wsClient struct {
	conn    *websocket.Conn
	stats   *stats
	msgs    chan envelope
	done    chan struct{}
	errMu   sync.Mutex
	readErr error
	mu      sync.Mutex
	once    sync.Once
}

type endpointStat struct {
	count     int64
	errors    int64
	durations []time.Duration
}

type stats struct {
	mu             sync.Mutex
	start          time.Time
	httpTotal      int64
	httpErrors     int64
	statuses       map[string]int64
	endpoints      map[string]*endpointStat
	wsConnects     int64
	wsConnErrors   int64
	wsMessages     int64
	wsAnswers      int64
	wsGamesStarted int64
	wsGamesOver    int64
	wsErrors       int64
}

func newStats() *stats {
	return &stats{
		start:     time.Now(),
		statuses:  map[string]int64{},
		endpoints: map[string]*endpointStat{},
	}
}

func (s *stats) recordHTTP(label string, status int, duration time.Duration, failed bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.httpTotal++
	if failed || status >= 400 {
		s.httpErrors++
	}
	s.statuses[strconv.Itoa(status)]++
	es := s.endpoints[label]
	if es == nil {
		es = &endpointStat{}
		s.endpoints[label] = es
	}
	es.count++
	if failed || status >= 400 {
		es.errors++
	}
	// Keep memory bounded for long stress runs.
	if len(es.durations) < 500_000 {
		es.durations = append(es.durations, duration)
	}
}

func (s *stats) recordWSConnect() {
	s.mu.Lock()
	s.wsConnects++
	s.mu.Unlock()
}

func (s *stats) recordWSConnectError() {
	s.mu.Lock()
	s.wsConnErrors++
	s.mu.Unlock()
}

func (s *stats) recordWSMessage() {
	s.mu.Lock()
	s.wsMessages++
	s.mu.Unlock()
}

func (s *stats) recordWSAnswer() {
	s.mu.Lock()
	s.wsAnswers++
	s.mu.Unlock()
}

func (s *stats) recordWSGameStarted() {
	s.mu.Lock()
	s.wsGamesStarted++
	s.mu.Unlock()
}

func (s *stats) recordWSGameOver() {
	s.mu.Lock()
	s.wsGamesOver++
	s.mu.Unlock()
}

func (s *stats) recordWSError() {
	s.mu.Lock()
	s.wsErrors++
	s.mu.Unlock()
}

func (s *stats) progressLine() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return fmt.Sprintf("t=%5.1fs http=%d err=%d wsConn=%d wsMsg=%d games=%d/%d wsErr=%d",
		time.Since(s.start).Seconds(), s.httpTotal, s.httpErrors, s.wsConnects, s.wsMessages,
		s.wsGamesOver, s.wsGamesStarted, s.wsErrors)
}

type latencyReport struct {
	AverageMs float64 `json:"averageMs"`
	P50Ms     float64 `json:"p50Ms"`
	P95Ms     float64 `json:"p95Ms"`
	P99Ms     float64 `json:"p99Ms"`
}

type endpointReport struct {
	Count     int64   `json:"count"`
	Errors    int64   `json:"errors"`
	AverageMs float64 `json:"averageMs"`
	P50Ms     float64 `json:"p50Ms"`
	P95Ms     float64 `json:"p95Ms"`
	P99Ms     float64 `json:"p99Ms"`
}

type httpReport struct {
	Total       int64                     `json:"total"`
	Errors      int64                     `json:"errors"`
	RPS         float64                   `json:"rps"`
	StatusCodes map[string]int64          `json:"statusCodes"`
	LatencyMs   latencyReport             `json:"latencyMs"`
	Endpoints   map[string]endpointReport `json:"endpoints"`
}

type wsReport struct {
	Connections    int64 `json:"connections"`
	ConnectErrors  int64 `json:"connectErrors"`
	Messages       int64 `json:"messages"`
	Answers        int64 `json:"answers"`
	GamesStarted   int64 `json:"gamesStarted"`
	GamesCompleted int64 `json:"gamesCompleted"`
	Errors         int64 `json:"errors"`
}

type report struct {
	Mode      string     `json:"mode"`
	Users     int        `json:"users"`
	Duration  string     `json:"duration"`
	ElapsedS  float64    `json:"elapsedSeconds"`
	BaseURL   string     `json:"baseUrl"`
	HTTP      httpReport `json:"http"`
	WebSocket wsReport   `json:"webSocket"`
}

func percentile(sorted []time.Duration, p float64) float64 {
	if len(sorted) == 0 {
		return 0
	}
	idx := int(float64(len(sorted)-1) * p)
	if idx < 0 {
		idx = 0
	}
	if idx >= len(sorted) {
		idx = len(sorted) - 1
	}
	return float64(sorted[idx].Microseconds()) / 1000
}

func latencyOf(durations []time.Duration) latencyReport {
	if len(durations) == 0 {
		return latencyReport{}
	}
	sorted := append([]time.Duration(nil), durations...)
	sort.Slice(sorted, func(i, j int) bool { return sorted[i] < sorted[j] })
	var total time.Duration
	for _, d := range sorted {
		total += d
	}
	return latencyReport{
		AverageMs: float64(total.Microseconds()) / float64(len(sorted)) / 1000,
		P50Ms:     percentile(sorted, 0.50),
		P95Ms:     percentile(sorted, 0.95),
		P99Ms:     percentile(sorted, 0.99),
	}
}

func (s *stats) sniff() report {
	s.mu.Lock()
	defer s.mu.Unlock()
	elapsed := time.Since(s.start).Seconds()
	if elapsed <= 0 {
		elapsed = 1
	}
	var all []time.Duration
	eps := make(map[string]endpointReport, len(s.endpoints))
	for name, es := range s.endpoints {
		all = append(all, es.durations...)
		l := latencyOf(es.durations)
		eps[name] = endpointReport{
			Count: es.count, Errors: es.errors,
			AverageMs: l.AverageMs, P50Ms: l.P50Ms, P95Ms: l.P95Ms, P99Ms: l.P99Ms,
		}
	}
	statuses := make(map[string]int64, len(s.statuses))
	for k, v := range s.statuses {
		statuses[k] = v
	}
	return report{
		Duration: fmt.Sprintf("%.1fs", elapsed),
		ElapsedS: elapsed,
		HTTP: httpReport{
			Total: s.httpTotal, Errors: s.httpErrors, RPS: float64(s.httpTotal) / elapsed,
			StatusCodes: statuses, LatencyMs: latencyOf(all), Endpoints: eps,
		},
		WebSocket: wsReport{
			Connections: s.wsConnects, ConnectErrors: s.wsConnErrors,
			Messages: s.wsMessages, Answers: s.wsAnswers,
			GamesStarted: s.wsGamesStarted, GamesCompleted: s.wsGamesOver, Errors: s.wsErrors,
		},
	}
}

func main() {
	cfg := parseFlags()
	if err := run(cfg); err != nil {
		fmt.Fprintln(os.Stderr, "错误:", err)
		os.Exit(1)
	}
}

func parseFlags() config {
	var cfg config
	flag.StringVar(&cfg.baseURL, "url", "http://127.0.0.1:8080", "服务地址，例如 https://game.alistnas.top")
	flag.StringVar(&cfg.mode, "mode", "mixed", "压测模式: api / ws / mixed")
	flag.IntVar(&cfg.users, "users", 8, "并发虚拟用户数（ws/mixed 模式会被配对使用）")
	flag.DurationVar(&cfg.duration, "duration", 30*time.Second, "压测持续时间")
	flag.DurationVar(&cfg.ramp, "ramp", 0, "启动爬坡时间，例如 5s")
	flag.StringVar(&cfg.subject, "subject", "math", "题目学科")
	flag.IntVar(&cfg.maxLevel, "max-level", 2, "最高学段：1=初中，2=高中")
	flag.IntVar(&cfg.rounds, "rounds", 3, "练习/房间题目数")
	flag.IntVar(&cfg.seconds, "seconds", 8, "WS 房间每题秒数")
	flag.DurationVar(&cfg.timeout, "timeout", 10*time.Second, "单次 HTTP 请求/WS 等待超时")
	flag.StringVar(&cfg.accountsFile, "accounts", "", "可选账号文件，每行 username:password；默认自动创建访客")
	flag.BoolVar(&cfg.insecure, "insecure", false, "跳过 TLS 证书校验（仅测试环境）")
	flag.BoolVar(&cfg.jsonOut, "json", false, "以 JSON 输出最终结果")
	flag.DurationVar(&cfg.progress, "progress", 5*time.Second, "进度输出间隔，0 关闭")
	flag.BoolVar(&cfg.failOnError, "fail-on-error", false, "有任何错误时返回非 0")
	flag.Parse()
	cfg.baseURL = strings.TrimRight(cfg.baseURL, "/")
	return cfg
}

func validateConfig(cfg config) error {
	if cfg.users < 1 {
		return errors.New("users 必须大于 0")
	}
	if cfg.duration <= 0 {
		return errors.New("duration 必须大于 0")
	}
	if cfg.rounds < 1 || cfg.rounds > 20 {
		return errors.New("rounds 必须在 1-20 之间")
	}
	if cfg.seconds < 8 || cfg.seconds > 60 {
		return errors.New("seconds 必须在 8-60 之间")
	}
	if cfg.mode != "api" && cfg.mode != "ws" && cfg.mode != "mixed" {
		return errors.New("mode 只能是 api / ws / mixed")
	}
	if cfg.mode == "ws" && cfg.users%2 != 0 {
		return errors.New("ws 模式需要偶数 users（两个账号组成一个房间）")
	}
	if cfg.mode == "mixed" && cfg.users < 4 {
		return errors.New("mixed 模式至少需要 4 个 users")
	}
	if cfg.maxLevel < 1 || cfg.maxLevel > 2 {
		return errors.New("max-level 只能是 1 或 2")
	}
	return nil
}

func loadAccounts(path string) ([]account, error) {
	if strings.TrimSpace(path) == "" {
		return nil, nil
	}
	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	var out []account
	sc := bufio.NewScanner(f)
	for sc.Scan() {
		line := strings.TrimSpace(sc.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		parts := strings.SplitN(line, ":", 2)
		if len(parts) != 2 || strings.TrimSpace(parts[0]) == "" || parts[1] == "" {
			return nil, fmt.Errorf("账号文件行格式应为 username:password: %q", line)
		}
		out = append(out, account{username: strings.TrimSpace(parts[0]), password: parts[1]})
	}
	if err := sc.Err(); err != nil {
		return nil, err
	}
	return out, nil
}

func run(cfg config) error {
	if err := validateConfig(cfg); err != nil {
		return err
	}
	accounts, err := loadAccounts(cfg.accountsFile)
	if err != nil {
		return err
	}
	if len(accounts) > 0 && len(accounts) < cfg.users {
		return fmt.Errorf("账号文件只有 %d 个账号，少于 users=%d", len(accounts), cfg.users)
	}
	client := newAPIClient(cfg.baseURL, cfg.insecure, cfg.timeout, newStats())
	st := client.stats
	ctx, cancel := context.WithTimeout(context.Background(), cfg.duration)
	defer cancel()

	var wg sync.WaitGroup
	start := time.Now()
	startDelay := func(i, total int) {
		if cfg.ramp <= 0 || total < 2 {
			return
		}
		delay := cfg.ramp * time.Duration(i) / time.Duration(total)
		if d := time.Until(start.Add(delay)); d > 0 {
			select {
			case <-time.After(d):
			case <-ctx.Done():
			}
		}
	}

	apiUsers, wsUsers := cfg.users, 0
	if cfg.mode == "ws" {
		apiUsers, wsUsers = 0, cfg.users
	} else if cfg.mode == "mixed" {
		wsUsers = cfg.users / 2
		if wsUsers%2 != 0 {
			wsUsers--
		}
		apiUsers = cfg.users - wsUsers
	}

	for i := 0; i < apiUsers; i++ {
		idx := i
		wg.Add(1)
		go func() {
			defer wg.Done()
			startDelay(idx, apiUsers)
			var acc *account
			if len(accounts) > 0 {
				acc = &accounts[idx]
			}
			runAPIWorker(ctx, client, idx, acc, cfg)
		}()
	}
	wsAccountOffset := apiUsers
	for i := 0; i < wsUsers/2; i++ {
		idx := i
		wg.Add(1)
		go func() {
			defer wg.Done()
			startDelay(idx, wsUsers/2)
			var a1, a2 *account
			if len(accounts) > 0 {
				a1, a2 = &accounts[wsAccountOffset+idx*2], &accounts[wsAccountOffset+idx*2+1]
			}
			runWSPairWorker(ctx, client, idx, a1, a2, cfg, st)
		}()
	}

	done := make(chan struct{})
	if cfg.progress > 0 {
		go func() {
			ticker := time.NewTicker(cfg.progress)
			defer ticker.Stop()
			for {
				select {
				case <-ticker.C:
					fmt.Fprintln(os.Stderr, st.progressLine())
				case <-done:
					return
				}
			}
		}()
	}
	wg.Wait()
	close(done)
	cancel()
	rep := st.sniff()
	rep.Mode, rep.Users, rep.BaseURL = cfg.mode, cfg.users, cfg.baseURL

	if cfg.jsonOut {
		enc := json.NewEncoder(os.Stdout)
		enc.SetIndent("", "  ")
		if err := enc.Encode(rep); err != nil {
			return err
		}
	} else {
		printReport(rep)
	}
	if cfg.failOnError && (rep.HTTP.Errors > 0 || rep.WebSocket.ConnectErrors > 0 || rep.WebSocket.Errors > 0) {
		return fmt.Errorf("压测出现错误: HTTP=%d WS connect=%d WS=%d", rep.HTTP.Errors, rep.WebSocket.ConnectErrors, rep.WebSocket.Errors)
	}
	return nil
}

func startDelayFor(ctx context.Context, ramp time.Duration, idx, total int) {
	if ramp <= 0 || total < 2 {
		return
	}
	delay := ramp * time.Duration(idx) / time.Duration(total)
	if delay <= 0 {
		return
	}
	timer := time.NewTimer(delay)
	defer timer.Stop()
	select {
	case <-timer.C:
	case <-ctx.Done():
	}
}

func newAPIClient(base string, insecure bool, timeout time.Duration, st *stats) *apiClient {
	tr := &http.Transport{
		Proxy: http.ProxyFromEnvironment,
		TLSClientConfig: &tls.Config{
			InsecureSkipVerify: insecure, // #nosec G402 - explicit test flag
		},
	}
	return &apiClient{base: strings.TrimRight(base, "/"), client: &http.Client{Timeout: timeout, Transport: tr}, stats: st}
}

func (a *apiClient) doJSON(ctx context.Context, method, path string, body any, out any) error {
	var reader io.Reader
	if body != nil {
		b, err := json.Marshal(body)
		if err != nil {
			return err
		}
		reader = bytes.NewReader(b)
	}
	req, err := http.NewRequestWithContext(ctx, method, a.base+path, reader)
	if err != nil {
		return err
	}
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	if token := tokenFromContext(ctx); token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	start := time.Now()
	resp, err := a.client.Do(req)
	dur := time.Since(start)
	// Requests cancelled because the run deadline elapsed are expected
	// shutdown noise, not server errors.
	if err != nil && ctx.Err() != nil && (errors.Is(err, context.Canceled) || errors.Is(err, context.DeadlineExceeded)) {
		return err
	}
	status := 0
	if resp != nil {
		status = resp.StatusCode
	}
	label := endpointLabel(method, path)
	a.stats.recordHTTP(label, status, dur, err != nil || status < 200 || status >= 300)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if status < 200 || status >= 300 {
		snippet := strings.TrimSpace(string(data))
		if len(snippet) > 300 {
			snippet = snippet[:300]
		}
		return fmt.Errorf("%s %s: HTTP %d %s", method, path, status, snippet)
	}
	if out != nil && len(data) > 0 {
		if err := json.Unmarshal(data, out); err != nil {
			return fmt.Errorf("%s %s: 解析响应失败: %w", method, path, err)
		}
	}
	return nil
}

// token is attached to the context by each worker. It keeps the small API
// helper stateless while avoiding Authorization headers on anonymous calls.
type tokenKey struct{}

func withToken(ctx context.Context, token string) context.Context {
	return context.WithValue(ctx, tokenKey{}, token)
}

func tokenFromContext(ctx context.Context) string {
	v, _ := ctx.Value(tokenKey{}).(string)
	return v
}

func endpointLabel(method, path string) string {
	if strings.HasPrefix(path, "/api/practice/") && strings.HasSuffix(path, "/answer") {
		return method + " /api/practice/:id/answer"
	}
	if strings.HasPrefix(path, "/api/face-to-face/") {
		return method + " /api/face-to-face/:id"
	}
	return method + " " + path
}

func (a *apiClient) authenticate(ctx context.Context, nickname string, acc *account) (identity, error) {
	if acc != nil {
		var resp struct {
			Token string `json:"token"`
			User  struct {
				ID       int64  `json:"id"`
				Username string `json:"username"`
			} `json:"user"`
		}
		err := a.doJSON(ctx, http.MethodPost, "/api/auth/login", map[string]string{
			"username": acc.username, "password": acc.password,
		}, &resp)
		if err != nil {
			return identity{}, err
		}
		return identity{token: resp.Token, userID: resp.User.ID, username: resp.User.Username}, nil
	}
	var resp struct {
		Token string `json:"token"`
		User  struct {
			ID       int64  `json:"id"`
			Username string `json:"username"`
		} `json:"user"`
	}
	if err := a.doJSON(ctx, http.MethodPost, "/api/auth/guest", map[string]string{"nickname": nickname}, &resp); err != nil {
		return identity{}, err
	}
	return identity{token: resp.Token, userID: resp.User.ID, username: resp.User.Username, guest: true}, nil
}

type practiceStartResponse struct {
	SessionID string             `json:"sessionId"`
	Questions []practiceQuestion `json:"questions"`
}

type practiceQuestion struct {
	ID    int64  `json:"id"`
	QType string `json:"qtype"`
	Mode  string `json:"mode"`
}

func practiceAnswer(q practiceQuestion) map[string]any {
	out := map[string]any{"questionId": q.ID}
	if q.Mode == "choice" || q.QType == "choice" {
		index := 0
		out["index"] = &index
	} else {
		out["text"] = "loadtest"
	}
	return out
}

func runAPIWorker(ctx context.Context, client *apiClient, idx int, acc *account, cfg config) {
	id, err := client.authenticate(ctx, fmt.Sprintf("压测%d", idx+1), acc)
	if err != nil {
		return
	}
	authed := withToken(ctx, id.token)
	for ctx.Err() == nil {
		var start practiceStartResponse
		err := client.doJSON(authed, http.MethodPost, "/api/practice", map[string]any{
			"mode": "standard", "rounds": cfg.rounds, "subject": cfg.subject, "maxLevel": cfg.maxLevel,
		}, &start)
		if err != nil {
			if ctx.Err() != nil {
				return
			}
			continue
		}
		for _, q := range start.Questions {
			if ctx.Err() != nil {
				return
			}
			err := client.doJSON(authed, http.MethodPost, "/api/practice/"+start.SessionID+"/answer", practiceAnswer(q), nil)
			if err != nil && ctx.Err() != nil {
				return
			}
		}
	}
}

func runWSPairWorker(ctx context.Context, client *apiClient, idx int, a1, a2 *account, cfg config, st *stats) {
	for ctx.Err() == nil {
		id1, err := client.authenticate(ctx, fmt.Sprintf("压测A%d", idx+1), a1)
		if err != nil {
			if ctx.Err() == nil {
				st.recordWSConnectError()
			}
			return
		}
		id2, err := client.authenticate(ctx, fmt.Sprintf("压测B%d", idx+1), a2)
		if err != nil {
			if ctx.Err() == nil {
				st.recordWSConnectError()
			}
			return
		}
		host, err := connectWS(ctx, client, id1, cfg)
		if err != nil {
			if ctx.Err() == nil {
				st.recordWSConnectError()
			}
			return
		}
		guest, err := connectWS(ctx, client, id2, cfg)
		if err != nil {
			host.close()
			if ctx.Err() == nil {
				st.recordWSConnectError()
			}
			return
		}
		err = playRoom(ctx, host, guest, st, cfg)
		host.close()
		guest.close()
		if err != nil {
			if ctx.Err() == nil {
				st.recordWSError()
				// Avoid a tight error loop against a broken deployment.
				select {
				case <-time.After(300 * time.Millisecond):
				case <-ctx.Done():
					return
				}
			}
			continue
		}
	}
}

func connectWS(ctx context.Context, client *apiClient, id identity, cfg config) (*wsClient, error) {
	var ticketResp struct {
		Ticket string `json:"ticket"`
		WSPath string `json:"wsPath"`
	}
	err := client.doJSON(withToken(ctx, id.token), http.MethodPost, "/api/auth/ws-ticket", nil, &ticketResp)
	if err != nil {
		return nil, err
	}
	u, err := url.Parse(client.base)
	if err != nil {
		return nil, err
	}
	if u.Scheme == "http" {
		u.Scheme = "ws"
	} else if u.Scheme == "https" {
		u.Scheme = "wss"
	}
	u.Path = "/ws"
	q := u.Query()
	q.Set("ticket", ticketResp.Ticket)
	u.RawQuery = q.Encode()
	dialer := websocket.Dialer{
		HandshakeTimeout: cfg.timeout,
		TLSClientConfig: &tls.Config{
			InsecureSkipVerify: cfg.insecure, // #nosec G402 - explicit test flag
		},
	}
	conn, _, err := dialer.DialContext(ctx, u.String(), nil)
	if err != nil {
		return nil, err
	}
	c := &wsClient{
		conn: conn, stats: client.stats,
		msgs: make(chan envelope, 1024), done: make(chan struct{}),
	}
	go c.readLoop()
	if _, err := c.waitFor(ctx, cfg.timeout, "connected"); err != nil {
		c.close()
		return nil, err
	}
	c.stats.recordWSConnect()
	return c, nil
}

func (c *wsClient) send(msgType string, payload any) error {
	env := map[string]any{"type": msgType}
	if payload != nil {
		env["payload"] = payload
	}
	data, err := json.Marshal(env)
	if err != nil {
		return err
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	_ = c.conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
	return c.conn.WriteMessage(websocket.TextMessage, data)
}

func (c *wsClient) close() {
	c.once.Do(func() {
		close(c.done)
		_ = c.conn.WriteControl(websocket.CloseMessage,
			websocket.FormatCloseMessage(websocket.CloseNormalClosure, "loadtest done"),
			time.Now().Add(time.Second))
		_ = c.conn.Close()
	})
}

func (c *wsClient) readLoop() {
	defer func() {
		c.close()
		close(c.msgs)
	}()
	for {
		_, data, err := c.conn.ReadMessage()
		if err != nil {
			c.errMu.Lock()
			c.readErr = err
			c.errMu.Unlock()
			return
		}
		var env envelope
		if err := json.Unmarshal(data, &env); err != nil {
			continue
		}
		c.stats.recordWSMessage()
		select {
		case c.msgs <- env:
		case <-c.done:
			return
		}
	}
}

func (c *wsClient) waitFor(ctx context.Context, timeout time.Duration, types ...string) (envelope, error) {
	timer := time.NewTimer(timeout)
	defer timer.Stop()
	for {
		select {
		case <-ctx.Done():
			return envelope{}, ctx.Err()
		case <-timer.C:
			return envelope{}, fmt.Errorf("WS 等待 %s 超时", strings.Join(types, "/"))
		case env, ok := <-c.msgs:
			if !ok {
				c.errMu.Lock()
				err := c.readErr
				c.errMu.Unlock()
				if err != nil {
					return envelope{}, err
				}
				return envelope{}, errors.New("WS 连接已关闭")
			}
			for _, t := range types {
				if env.Type == t {
					return env, nil
				}
			}
			if env.Type == "error" {
				var p struct {
					Code    string `json:"code"`
					Message string `json:"message"`
				}
				_ = json.Unmarshal(env.Payload, &p)
				return envelope{}, fmt.Errorf("WS error %s: %s", p.Code, p.Message)
			}
		}
	}
}

func (c *wsClient) waitRoom(ctx context.Context, timeout time.Duration, pred func(*roomView) bool) (*roomView, error) {
	deadline := time.Now().Add(timeout)
	for {
		left := time.Until(deadline)
		if left <= 0 {
			return nil, errors.New("等待房间状态超时")
		}
		env, err := c.waitFor(ctx, left, "room_state")
		if err != nil {
			return nil, err
		}
		var p struct {
			Room *roomView `json:"room"`
		}
		if err := json.Unmarshal(env.Payload, &p); err != nil {
			continue
		}
		if pred(p.Room) {
			return p.Room, nil
		}
	}
}

func allReady(players []playerView) bool {
	if len(players) < 2 {
		return false
	}
	for _, p := range players {
		if !p.Ready {
			return false
		}
	}
	return true
}

func playRoom(ctx context.Context, host, guest *wsClient, st *stats, cfg config) error {
	// Host creates a deterministic room; guest joins by code. This performs
	// the same room lifecycle as the browser client without needing UI state.
	if err := host.send("create_room", map[string]any{
		"maxPlayers": 2, "rounds": cfg.rounds, "secondsPerQuestion": cfg.seconds,
		"mode": "standard", "subject": cfg.subject, "maxLevel": cfg.maxLevel,
	}); err != nil {
		return err
	}
	hostRoom, err := host.waitRoom(ctx, cfg.timeout, func(r *roomView) bool {
		return r != nil && r.Code != "" && len(r.Players) == 1
	})
	if err != nil {
		return err
	}
	code := hostRoom.Code
	if err := guest.send("join_room", map[string]any{"code": code}); err != nil {
		return err
	}
	if _, err := guest.waitRoom(ctx, cfg.timeout, func(r *roomView) bool {
		return r != nil && r.Code == code
	}); err != nil {
		return err
	}
	if _, err := host.waitRoom(ctx, cfg.timeout, func(r *roomView) bool {
		return r != nil && r.Code == code && len(r.Players) >= 2
	}); err != nil {
		return err
	}
	if err := host.send("ready", map[string]any{"ready": true}); err != nil {
		return err
	}
	if err := guest.send("ready", map[string]any{"ready": true}); err != nil {
		return err
	}
	if _, err := host.waitRoom(ctx, cfg.timeout, func(r *roomView) bool {
		return r != nil && r.Code == code && allReady(r.Players)
	}); err != nil {
		return err
	}
	if err := host.send("start_game", nil); err != nil {
		return err
	}
	if _, err := host.waitFor(ctx, cfg.timeout, "game_start"); err != nil {
		return err
	}
	st.recordWSGameStarted()

	// Both connections must read concurrently while the game is running.
	errCh := make(chan error, 2)
	var wg sync.WaitGroup
	for _, c := range []*wsClient{host, guest} {
		wg.Add(1)
		go func(c *wsClient) {
			defer wg.Done()
			errCh <- playQuestions(ctx, c, st, time.Duration(cfg.seconds+8)*time.Second+cfg.timeout)
		}(c)
	}
	wg.Wait()
	close(errCh)
	var firstErr error
	for err := range errCh {
		if err != nil && firstErr == nil {
			firstErr = err
		}
	}
	if firstErr != nil {
		return firstErr
	}
	st.recordWSGameOver()
	// Leave the room so account-file runs can reconnect the same accounts and
	// create a fresh room without being attached to the finished room.
	_ = host.send("leave_room", nil)
	_ = guest.send("leave_room", nil)
	_, _ = host.waitRoom(ctx, cfg.timeout, func(r *roomView) bool { return r == nil })
	_, _ = guest.waitRoom(ctx, cfg.timeout, func(r *roomView) bool { return r == nil })
	return nil
}

func playQuestions(ctx context.Context, c *wsClient, st *stats, wait time.Duration) error {
	for {
		// A question may take seconds to arrive; allow the full round while
		// still respecting the caller's deadline.
		env, err := c.waitFor(ctx, wait, "question", "game_over")
		if err != nil {
			return err
		}
		if env.Type == "game_over" {
			return nil
		}
		var q struct {
			Question struct {
				Mode  string `json:"mode"`
				QType string `json:"qtype"`
			} `json:"question"`
		}
		if err := json.Unmarshal(env.Payload, &q); err != nil {
			continue
		}
		answer := map[string]any{}
		if q.Question.Mode == "choice" || q.Question.QType == "choice" {
			answer["index"] = 0
		} else {
			answer["text"] = "loadtest"
		}
		if err := c.send("answer", answer); err != nil {
			return err
		}
		st.recordWSAnswer()
		// Make the generated answer pattern deterministic but not a tight
		// zero-latency replay; server exemptions still apply.
		select {
		case <-time.After(time.Duration(rand.IntN(15)+5) * time.Millisecond):
		case <-ctx.Done():
			return ctx.Err()
		}
	}
}

func printReport(rep report) {
	fmt.Printf("压测完成: mode=%s users=%d 用时=%.1fs\n", rep.Mode, rep.Users, rep.ElapsedS)
	fmt.Printf("HTTP: 请求=%d 错误=%d RPS=%.1f 状态=%v\n", rep.HTTP.Total, rep.HTTP.Errors, rep.HTTP.RPS, rep.HTTP.StatusCodes)
	fmt.Printf("HTTP 延迟: 平均=%.2fms p50=%.2fms p95=%.2fms p99=%.2fms\n",
		rep.HTTP.LatencyMs.AverageMs, rep.HTTP.LatencyMs.P50Ms, rep.HTTP.LatencyMs.P95Ms, rep.HTTP.LatencyMs.P99Ms)
	fmt.Printf("WebSocket: 连接=%d 连接错误=%d 消息=%d 答题=%d 开局=%d 完局=%d 错误=%d\n",
		rep.WebSocket.Connections, rep.WebSocket.ConnectErrors, rep.WebSocket.Messages,
		rep.WebSocket.Answers, rep.WebSocket.GamesStarted, rep.WebSocket.GamesCompleted, rep.WebSocket.Errors)
	fmt.Println("HTTP 端点:")
	names := make([]string, 0, len(rep.HTTP.Endpoints))
	for name := range rep.HTTP.Endpoints {
		names = append(names, name)
	}
	sort.Strings(names)
	for _, name := range names {
		e := rep.HTTP.Endpoints[name]
		fmt.Printf("  %-36s count=%d errors=%d p95=%.2fms\n", name, e.Count, e.Errors, e.P95Ms)
	}
}
