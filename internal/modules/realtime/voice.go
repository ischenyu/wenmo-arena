package realtime

import (
	"strings"
	"time"
)

const (
	voiceMagic0  = 0x56
	voiceMagic1  = 0x4D
	voiceVersion = 1
	voiceHeader  = 10
)

// handleVoiceFrame 接收客户端 Opus/PCM 中转帧并广播给同房间其他语音玩家。
// 帧格式（小端）：
//
//	[0]='V' [1]='M' [2]=version [3]=slot [4:8]=seq [8]=flags [9:]=PCM16LE mono
//
// 服务端仅改写 slot，不解码音频，因此中转开销很低。
func (h *Hub) handleVoiceFrame(c *Client, data []byte) {
	if len(data) <= voiceHeader || len(data) > h.cfg.VoiceFrameMaxLen {
		return
	}
	if data[0] != voiceMagic0 || data[1] != voiceMagic1 || data[2] != voiceVersion {
		return
	}
	room := h.roomFor(c)
	if room == nil {
		return
	}
	room.mu.Lock()
	player := room.findPlayerLocked(c.user.ID)
	if player == nil || !player.VoiceEnabled || player.Conn != c || room.closed {
		room.mu.Unlock()
		return
	}
	data[3] = byte(player.VoiceSlot)
	recipients := make([]*Client, 0, len(room.players)-1)
	for _, p := range room.players {
		if p.User.ID != c.user.ID && p.Conn != nil && p.VoiceEnabled {
			recipients = append(recipients, p.Conn)
		}
	}
	room.mu.Unlock()
	for _, peer := range recipients {
		peer.SendBinary(data)
	}
}

func (h *Hub) voiceJoin(c *Client) {
	room := h.roomFor(c)
	if room == nil {
		c.sendError("not_in_room", "请先加入房间")
		return
	}
	room.mu.Lock()
	p := room.findPlayerLocked(c.user.ID)
	if p == nil {
		room.mu.Unlock()
		c.sendError("not_in_room", "你不在房间里")
		return
	}
	p.VoiceEnabled = true
	if p.VoiceMode != "p2p" && p.VoiceMode != "relay" {
		p.VoiceMode = "p2p"
	}
	room.lastActive = time.Now()
	roster := room.voiceRosterLocked()
	room.mu.Unlock()
	room.broadcastPayload(TypeVoiceRoster, roster)
	room.broadcastState()
	c.sendToast("success", "语音已开启，优先尝试 P2P 直连")
}

func (h *Hub) voiceLeave(c *Client) {
	room := h.roomFor(c)
	if room == nil {
		return
	}
	room.mu.Lock()
	p := room.findPlayerLocked(c.user.ID)
	if p == nil {
		room.mu.Unlock()
		return
	}
	p.VoiceEnabled = false
	room.lastActive = time.Now()
	roster := room.voiceRosterLocked()
	room.mu.Unlock()
	room.broadcastPayload(TypeVoiceRoster, roster)
	room.broadcastState()
}

func (h *Hub) voiceMode(c *Client, mode string) {
	mode = strings.ToLower(strings.TrimSpace(mode))
	if mode != "p2p" && mode != "relay" {
		c.sendError("bad_voice_mode", "语音模式只能是 p2p 或 relay")
		return
	}
	room := h.roomFor(c)
	if room == nil {
		return
	}
	room.mu.Lock()
	p := room.findPlayerLocked(c.user.ID)
	if p == nil {
		room.mu.Unlock()
		return
	}
	p.VoiceMode = mode
	room.lastActive = time.Now()
	roster := room.voiceRosterLocked()
	room.mu.Unlock()
	room.broadcastPayload(TypeVoiceRoster, roster)
}

func (h *Hub) voiceSignal(c *Client, req VoiceSignalRequest) {
	if req.Target <= 0 || req.Target == c.user.ID || len(req.Data) == 0 || len(req.Data) > 16*1024 {
		return
	}
	room := h.roomFor(c)
	if room == nil {
		return
	}
	room.mu.Lock()
	from := room.findPlayerLocked(c.user.ID)
	target := room.findPlayerLocked(req.Target)
	if from == nil || target == nil || target.Conn == nil || !from.VoiceEnabled {
		room.mu.Unlock()
		return
	}
	conn := target.Conn
	room.mu.Unlock()
	conn.SendJSON(TypeVoiceSignalR, VoiceSignalEvent{From: c.user.ID, Data: req.Data})
}

func (r *Room) voiceRosterLocked() VoiceRoster {
	participants := make([]VoiceParticipant, 0, len(r.players))
	for _, p := range r.players {
		if p.VoiceEnabled {
			participants = append(participants, VoiceParticipant{
				UserID: p.User.ID, Nickname: p.User.Nickname, Slot: p.VoiceSlot,
				Mode: p.VoiceMode, Muted: false,
			})
		}
	}
	return VoiceRoster{Participants: participants, Relay: true, ServerNow: nowMS()}
}

func (r *Room) broadcastVoiceRoster() {
	r.mu.Lock()
	roster := r.voiceRosterLocked()
	conns := r.connsLocked()
	r.mu.Unlock()
	data := mustEnvelope(TypeVoiceRoster, roster)
	for _, c := range conns {
		c.SendRaw(data)
	}
}
