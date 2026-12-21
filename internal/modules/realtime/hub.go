package realtime

import (
	"context"
	"encoding/json"
	"log"
	"net/http"
	"strings"
	"sync"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/gorilla/websocket"

	"wenmo-arena/internal/auth"
	"wenmo-arena/internal/config"
	"wenmo-arena/internal/gameplay"
	"wenmo-arena/internal/iploc"
	"wenmo-arena/internal/metrics"
	"wenmo-arena/internal/models"
	"wenmo-arena/internal/store"
)

var upgrader = websocket.Upgrader{
	ReadBufferSize:    4096,
	WriteBufferSize:   4096,
	EnableCompression: false,
	CheckOrigin:       func(*http.Request) bool { return true },
}

type Hub struct {
	cfg     *config.Config
	store   *store.Store
	auth    *auth.Service
	geo     *iploc.Service
	modes   *gameplay.Service
	metrics *metrics.Metrics

	upgrader websocket.Upgrader

	mu       sync.RWMutex
	clients  map[int64]*Client
	rooms    map[string]*Room
	userRoom map[int64]string

	backgroundCancel context.CancelFunc
}

func NewHub(cfg *config.Config, st *store.Store, authSvc *auth.Service, geo *iploc.Service) *Hub {
	h := &Hub{
		cfg:      cfg,
		store:    st,
		auth:     authSvc,
		geo:      geo,
		modes:    gameplay.New(st, authSvc, cfg),
		clients:  make(map[int64]*Client),
		rooms:    make(map[string]*Room),
		userRoom: make(map[int64]string),
	}
	h.upgrader = upgrader
	h.upgrader.CheckOrigin = h.originAllowed
	return h
}

func (h *Hub) SetMetrics(m *metrics.Metrics) { h.metrics = m }

func (h *Hub) loadTestExempt(userID int64, username, ip string) bool {
	return h.cfg.IsLoadTestExemptIP(ip) || h.cfg.IsLoadTestExemptAccount(userID, username)
}

func (h *Hub) StartBackground(ctx context.Context) {
	ctx, cancel := context.WithCancel(ctx)
	h.backgroundCancel = cancel
	go func() {
		ticker := time.NewTicker(60 * time.Second)
		defer ticker.Stop()
		lastFaceCleanup := time.Now()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				h.cleanupRooms()
				// 面对面比赛在结算后仍需保留，供前端刷新结果；这里只清理一天前的旧局。
				if time.Since(lastFaceCleanup) >= 6*time.Hour {
					lastFaceCleanup = time.Now()
					if err := h.store.CleanupFaceMatches(ctx); err != nil {
						log.Printf("清理面对面比赛失败: %v", err)
					}
				}
			}
		}
	}()
}

func (h *Hub) Stop() {
	if h.backgroundCancel != nil {
		h.backgroundCancel()
	}
	h.mu.Lock()
	clients := make([]*Client, 0, len(h.clients))
	for _, c := range h.clients {
		clients = append(clients, c)
	}
	h.mu.Unlock()
	for _, c := range clients {
		c.Close("服务器维护中")
	}
}

func (h *Hub) OnlineCount() int {
	h.mu.RLock()
	defer h.mu.RUnlock()
	return len(h.clients)
}

func (h *Hub) originAllowed(r *http.Request) bool {
	origin := r.Header.Get("Origin")
	if origin == "" {
		return true
	}
	for _, allowed := range h.cfg.AllowedOrigins {
		if allowed == "*" || allowed == origin {
			return true
		}
	}
	// 同源部署（通过反代）始终允许。
	trimmed := strings.TrimPrefix(strings.TrimPrefix(origin, "https://"), "http://")
	if idx := strings.IndexByte(trimmed, '/'); idx >= 0 {
		trimmed = trimmed[:idx]
	}
	return trimmed == r.Host
}

func (h *Hub) HandleWebSocket(c *gin.Context) {
	ticket := c.Query("ticket")
	if ticket == "" {
		c.JSON(http.StatusUnauthorized, gin.H{"error": "缺少连接票据"})
		return
	}
	claims, err := h.auth.ParseWSTicket(ticket)
	if err != nil {
		c.JSON(http.StatusUnauthorized, gin.H{"error": "连接票据已失效，请重新进入房间"})
		return
	}
	user, err := h.store.GetUserByID(c.Request.Context(), claims.UserID)
	if err != nil || user.Status != "active" {
		c.JSON(http.StatusForbidden, gin.H{"error": "账号不可用"})
		return
	}
	ip := c.ClientIP()
	if h.geo != nil {
		user.IPLocation = h.geo.Lookup(ip)
	}
	if ip != "" && user.LastIP != ip {
		user.LastIP = ip
		_ = h.store.SetUserIP(c.Request.Context(), user.ID, ip)
	}
	conn, err := h.upgrader.Upgrade(c.Writer, c.Request, nil)
	if err != nil {
		log.Printf("websocket upgrade: %v", err)
		return
	}
	client := newClient(h, conn, user, c.ClientIP())
	h.register(client)
	go client.WritePump()
	client.ReadPump()
}

func (h *Hub) register(c *Client) {
	h.mu.Lock()
	old := h.clients[c.user.ID]
	h.clients[c.user.ID] = c
	roomCode := h.userRoom[c.user.ID]
	var room *Room
	if roomCode != "" {
		room = h.rooms[roomCode]
	}
	h.mu.Unlock()

	if old != nil && old != c {
		old.CloseWithCode("账号已在其他窗口登录", 4001)
	}
	c.SendJSON(TypeConnected, ConnectedPayload{
		User:      c.user,
		RoomCode:  roomCode,
		ServerNow: nowMS(),
	})
	if room != nil {
		room.attach(c)
	}
	h.broadcastOnline()
}

func (h *Hub) onDisconnect(c *Client) {
	h.mu.Lock()
	removed := false
	if current, ok := h.clients[c.user.ID]; ok && current == c {
		delete(h.clients, c.user.ID)
		removed = true
	}
	roomCode := h.userRoom[c.user.ID]
	var room *Room
	if roomCode != "" {
		room = h.rooms[roomCode]
	}
	h.mu.Unlock()

	if room != nil {
		room.detach(c)
	}
	if removed {
		h.broadcastOnline()
	}
}

func (h *Hub) broadcastOnline() {
	count := h.OnlineCount()
	h.mu.RLock()
	clients := make([]*Client, 0, len(h.clients))
	for _, c := range h.clients {
		clients = append(clients, c)
	}
	h.mu.RUnlock()
	for _, c := range clients {
		c.SendJSON(TypeOnlineCount, gin.H{"count": count})
	}
}

func (h *Hub) handleMessage(c *Client, env *Envelope) {
	if h.metrics != nil {
		h.metrics.WSMessage(env.Type)
	}
	switch env.Type {
	case TypePing:
		c.SendJSON(TypePong, PongPayload{ClientTS: env.TS, ServerTS: nowMS(), Online: h.OnlineCount()})
	case TypeRoomList:
		h.sendRoomList(c)
	case TypeCreateRoom:
		var req createRoomRequest
		if decodePayload(env, &req, c) {
			h.createRoom(c, req)
		}
	case TypeJoinRoom:
		var req joinRoomRequest
		if decodePayload(env, &req, c) {
			h.joinRoom(c, req.Code)
		}
	case TypeQuickMatch:
		h.quickMatch(c)
	case TypeLeaveRoom:
		h.leaveRoom(c)
	case TypeReady:
		var req readyRequest
		if decodePayload(env, &req, c) {
			h.setReady(c, req.Ready)
		}
	case TypeUpdateRoom:
		var req createRoomRequest
		if decodePayload(env, &req, c) {
			h.updateRoom(c, req)
		}
	case TypeStartGame:
		h.startGame(c)
	case TypeAnswer:
		var req answerRequest
		if decodePayload(env, &req, c) {
			h.submitAnswer(c, req)
		}
	case TypeChat:
		var req ChatRequest
		if decodePayload(env, &req, c) {
			h.chat(c, req.Content)
		}
	case TypeSync:
		h.sync(c)
	case TypeModeRequest:
		var req ModeRequestPayload
		if decodePayload(env, &req, c) {
			h.handleModeRequest(c, req)
		}
	case TypeVoiceJoin:
		h.voiceJoin(c)
	case TypeVoiceLeave:
		h.voiceLeave(c)
	case TypeVoiceMode:
		var req VoiceModeRequest
		if decodePayload(env, &req, c) {
			h.voiceMode(c, req.Mode)
		}
	case TypeVoiceSignal:
		var req VoiceSignalRequest
		if decodePayload(env, &req, c) {
			h.voiceSignal(c, req)
		}
	default:
		c.sendError("unknown_type", "未知的消息类型")
	}
}

func decodePayload(env *Envelope, dst any, c *Client) bool {
	if len(env.Payload) == 0 {
		c.sendError("bad_payload", "缺少消息内容")
		return false
	}
	if err := json.Unmarshal(env.Payload, dst); err != nil {
		c.sendError("bad_payload", "消息参数格式不正确")
		return false
	}
	return true
}

func (h *Hub) roomFor(c *Client) *Room {
	code := c.RoomCode()
	if code == "" {
		return nil
	}
	h.mu.RLock()
	room := h.rooms[code]
	h.mu.RUnlock()
	return room
}

func (h *Hub) broadcastRoomList() {
	h.mu.RLock()
	rooms := make([]*Room, 0, len(h.rooms))
	for _, r := range h.rooms {
		rooms = append(rooms, r)
	}
	clients := make([]*Client, 0, len(h.clients))
	for _, c := range h.clients {
		if c.RoomCode() == "" {
			clients = append(clients, c)
		}
	}
	h.mu.RUnlock()
	items := make([]RoomSummary, 0, len(rooms))
	for _, r := range rooms {
		items = append(items, r.summary())
	}
	data := mustEnvelope(TypeRoomListData, RoomListPayload{Rooms: items})
	for _, c := range clients {
		c.SendRaw(data)
	}
}

func (h *Hub) sendRoomList(c *Client) {
	h.mu.RLock()
	rooms := make([]*Room, 0, len(h.rooms))
	for _, r := range h.rooms {
		rooms = append(rooms, r)
	}
	h.mu.RUnlock()
	items := make([]RoomSummary, 0, len(rooms))
	for _, r := range rooms {
		items = append(items, r.summary())
	}
	c.SendJSON(TypeRoomListData, RoomListPayload{Rooms: items})
}

func (h *Hub) sync(c *Client) {
	if room := h.roomFor(c); room != nil {
		room.sendState(c)
		return
	}
	c.SendJSON(TypeRoomState, gin.H{"room": nil})
	h.sendRoomList(c)
}

func (h *Hub) createRoom(c *Client, req createRoomRequest) {
	if c.RoomCode() != "" {
		c.sendError("already_in_room", "请先离开当前房间")
		return
	}
	cfg, err := h.normalizeConfig(req)
	if err != nil {
		c.sendError("bad_room_config", err.Error())
		return
	}
	code := h.newRoomCode()
	room := newRoom(h, code, cfg, c)
	h.mu.Lock()
	h.rooms[code] = room
	h.userRoom[c.user.ID] = code
	h.mu.Unlock()
	c.setRoomCode(code)
	room.broadcastState()
	room.broadcastSystem("房间创建好了，等朋友进来吧")
	h.recordActivity(c, "room_create", cfg.Subject, cfg.Mode, nil)
	h.sendRoomList(c)
	h.broadcastRoomList()
}

func (h *Hub) normalizeConfig(req createRoomRequest) (RoomConfig, error) {
	if req.MaxPlayers == 0 {
		req.MaxPlayers = 4
	}
	if req.Rounds == 0 {
		req.Rounds = h.cfg.DefaultRounds
	}
	if req.SecondsPerQuestion == 0 {
		req.SecondsPerQuestion = h.cfg.DefaultSeconds
	}
	if req.MaxPlayers < h.cfg.GameMinPlayers || req.MaxPlayers > h.cfg.GameMaxPlayers {
		return RoomConfig{}, errString("人数需在 2-6 人之间")
	}
	if req.Rounds < 3 || req.Rounds > 20 {
		return RoomConfig{}, errString("题目数量需在 3-20 之间")
	}
	if req.SecondsPerQuestion < 8 || req.SecondsPerQuestion > 60 {
		return RoomConfig{}, errString("每题时间需在 8-60 秒之间")
	}
	workIDs := make([]int64, 0, len(req.WorkIDs))
	workIDs = append(workIDs, req.WorkIDs...)
	if workIDs == nil {
		workIDs = []int64{}
	}
	difficulty := make([]int, 0, len(req.Difficulty))
	for _, d := range req.Difficulty {
		if d >= 1 && d <= 3 {
			difficulty = append(difficulty, d)
		}
	}
	qtypes := make([]string, 0, len(req.QTypes))
	for _, t := range req.QTypes {
		if t = strings.TrimSpace(t); t != "" {
			qtypes = append(qtypes, t)
		}
	}
	subject := strings.TrimSpace(req.Subject)
	if subject == "" {
		subject = "chinese"
	}
	mode := strings.ToLower(strings.TrimSpace(req.Mode))
	if mode == "" {
		mode = "standard"
	}
	if mode != "standard" && mode != "extreme" {
		return RoomConfig{}, errString("房间模式只能是 standard 或 extreme")
	}
	if mode == "extreme" && (req.DurationMinutes < 1 || req.DurationMinutes > 10) {
		return RoomConfig{}, errString("极限模式时长需为 1-10 分钟")
	}
	if req.MaxLevel < 0 {
		req.MaxLevel = 0
	}
	return RoomConfig{
		MaxPlayers: req.MaxPlayers, Rounds: req.Rounds,
		SecondsPerQuestion: req.SecondsPerQuestion, Mode: mode, DurationMinutes: req.DurationMinutes,
		Subject: subject, MaxLevel: req.MaxLevel,
		WorkIDs: workIDs, QTypes: qtypes, Difficulty: difficulty,
	}, nil
}

func (h *Hub) joinRoom(c *Client, code string) {
	code = strings.ToUpper(strings.TrimSpace(code))
	if code == "" {
		c.sendError("bad_code", "请输入房间号")
		return
	}
	if current := c.RoomCode(); current == code {
		if room := h.roomFor(c); room != nil {
			room.attach(c)
		}
		return
	}
	if c.RoomCode() != "" {
		c.sendError("already_in_room", "请先离开当前房间")
		return
	}
	h.mu.RLock()
	room := h.rooms[code]
	h.mu.RUnlock()
	if room == nil {
		c.sendError("room_not_found", "房间不存在或已解散")
		return
	}
	if err := room.join(c); err != nil {
		c.sendError("join_failed", err.Error())
		return
	}
	h.mu.Lock()
	h.userRoom[c.user.ID] = code
	h.mu.Unlock()
	c.setRoomCode(code)
	room.broadcastState()
	room.broadcastSystem(c.user.Nickname + " 加入了房间")
	h.recordActivity(c, "room_join", room.cfg.Subject, room.cfg.Mode, nil)
	h.sendRoomList(c)
	h.broadcastRoomList()
}

func (h *Hub) quickMatch(c *Client) {
	if c.RoomCode() != "" {
		if room := h.roomFor(c); room != nil {
			room.sendState(c)
			return
		}
	}
	h.mu.RLock()
	var target *Room
	for _, r := range h.rooms {
		if r.canJoin() {
			if target == nil || r.playerCount() < target.playerCount() {
				target = r
			}
		}
	}
	h.mu.RUnlock()
	if target != nil {
		if err := target.join(c); err == nil {
			h.mu.Lock()
			h.userRoom[c.user.ID] = target.code
			h.mu.Unlock()
			c.setRoomCode(target.code)
			target.broadcastState()
			target.broadcastSystem(c.user.Nickname + " 加入了房间")
			h.recordActivity(c, "room_join", target.cfg.Subject, target.cfg.Mode, nil)
			h.broadcastRoomList()
			return
		}
	}
	cfg, _ := h.normalizeConfig(createRoomRequest{})
	code := h.newRoomCode()
	room := newRoom(h, code, cfg, c)
	h.mu.Lock()
	h.rooms[code] = room
	h.userRoom[c.user.ID] = code
	h.mu.Unlock()
	c.setRoomCode(code)
	room.broadcastState()
	room.broadcastSystem("匹配成功，房间已创建，等朋友进来吧")
	h.recordActivity(c, "room_create", cfg.Subject, cfg.Mode, nil)
	h.broadcastRoomList()
}

func (h *Hub) leaveRoom(c *Client) {
	room := h.roomFor(c)
	if room == nil {
		c.setRoomCode("")
		c.SendJSON(TypeRoomState, gin.H{"room": nil})
		return
	}
	if room.status == "playing" {
		c.sendError("game_running", "对局进行中，暂时无法离开")
		return
	}
	h.recordActivity(c, "room_leave", room.cfg.Subject, room.cfg.Mode, nil)
	empty := room.removePlayer(c.user.ID)
	h.mu.Lock()
	delete(h.userRoom, c.user.ID)
	if empty {
		delete(h.rooms, room.code)
	}
	h.mu.Unlock()
	c.setRoomCode("")
	c.SendJSON(TypeRoomState, gin.H{"room": nil})
	if !empty {
		room.broadcastState()
		room.broadcastSystem(c.user.Nickname + " 离开了房间")
	}
	h.sendRoomList(c)
	h.broadcastRoomList()
}

func (h *Hub) setReady(c *Client, ready bool) {
	room := h.roomFor(c)
	if room == nil {
		c.sendError("not_in_room", "你还没有加入房间")
		return
	}
	if err := room.setReady(c.user.ID, ready); err != nil {
		c.sendError("ready_failed", err.Error())
		return
	}
	room.broadcastState()
	h.recordActivity(c, "room_ready", room.cfg.Subject, room.cfg.Mode, map[string]any{"ready": ready})
}

func (h *Hub) updateRoom(c *Client, req createRoomRequest) {
	room := h.roomFor(c)
	if room == nil {
		c.sendError("not_in_room", "你还没有加入房间")
		return
	}
	cfg, err := h.normalizeConfig(req)
	if err != nil {
		c.sendError("bad_room_config", err.Error())
		return
	}
	if err := room.updateConfig(c.user.ID, cfg); err != nil {
		c.sendError("update_failed", err.Error())
		return
	}
	room.broadcastState()
	room.broadcastSystem("房主更新了房间设置")
	h.recordActivity(c, "room_update", cfg.Subject, cfg.Mode, nil)
}

func (h *Hub) startGame(c *Client) {
	room := h.roomFor(c)
	if room == nil {
		c.sendError("not_in_room", "你还没有加入房间")
		return
	}
	players := room.playerSnapshot()
	for _, p := range players {
		ip := p.User.LastIP
		if p.Conn != nil && p.Conn.ip != "" {
			ip = p.Conn.ip
		}
		if h.loadTestExempt(p.User.ID, p.User.Username, ip) {
			continue
		}
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		count, err := h.store.CountGameStartsSince(ctx, p.User.ID, time.Now().Add(-time.Hour))
		cancel()
		if err != nil {
			c.sendError("game_limit_check_failed", "对局次数校验失败，请稍后再试")
			return
		}
		if count >= h.cfg.GameHourlyLimit {
			c.sendError("game_limit", "本小时对局次数已达上限，请稍后再试")
			return
		}
	}
	if err := room.start(c.user.ID); err != nil {
		c.sendError("start_failed", err.Error())
		return
	}
	for _, p := range players {
		if p.Conn != nil {
			h.recordActivity(p.Conn, "room_start", room.cfg.Subject, room.cfg.Mode, nil)
			continue
		}
		uid := p.User.ID
		_ = h.store.RecordActivity(context.Background(), models.ActivityEvent{
			UserID: &uid, EventType: "room_start", Mode: room.cfg.Mode, Subject: room.cfg.Subject,
		})
	}
	h.broadcastRoomList()
}

func (h *Hub) submitAnswer(c *Client, req answerRequest) {
	room := h.roomFor(c)
	if room == nil {
		c.sendError("not_in_room", "你还没有加入房间")
		return
	}
	if err := room.submitAnswer(c.user.ID, req); err != nil {
		c.sendError("answer_failed", err.Error())
		return
	}
	c.SendJSON(TypeAnswerAck, AnswerAckPayload{Accepted: true, ServerNow: nowMS()})
}

func (h *Hub) chat(c *Client, content string) {
	content = strings.TrimSpace(content)
	if content == "" {
		return
	}
	if len([]rune(content)) > 200 {
		c.sendError("chat_too_long", "消息不能超过 200 字")
		return
	}
	if !c.checkChatRate() {
		c.sendError("chat_rate", "发言太快了，歇一歇")
		return
	}
	room := h.roomFor(c)
	if room == nil {
		c.sendError("not_in_room", "你还没有加入房间")
		return
	}
	location := c.user.IPLocation
	if h.geo != nil {
		location = h.geo.Lookup(c.user.LastIP)
	}
	room.broadcastJSON(TypeChatMessage, ChatMessage{
		UserID: c.user.ID, Nickname: c.user.Nickname, Avatar: c.user.Avatar,
		IPLocation: location, IsGuest: c.user.IsGuest, Content: content, Time: nowMS(),
	})
	h.recordActivity(c, "room_chat", room.cfg.Subject, room.cfg.Mode, nil)
}

func (h *Hub) newRoomCode() string {
	const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
	for {
		code := make([]byte, 6)
		for i := range code {
			code[i] = alphabet[randomInt(len(alphabet))]
		}
		h.mu.RLock()
		_, exists := h.rooms[string(code)]
		h.mu.RUnlock()
		if !exists {
			return string(code)
		}
	}
}

func (h *Hub) cleanupRooms() {
	now := time.Now()
	h.mu.RLock()
	rooms := make([]*Room, 0, len(h.rooms))
	for _, r := range h.rooms {
		rooms = append(rooms, r)
	}
	h.mu.RUnlock()
	for _, r := range rooms {
		if r.shouldCleanup(now) {
			h.mu.Lock()
			delete(h.rooms, r.code)
			for _, p := range r.playerIDs() {
				delete(h.userRoom, p)
			}
			h.mu.Unlock()
			r.closeRoom()
			h.broadcastRoomList()
		}
	}
}

type errString string

func (e errString) Error() string { return string(e) }
