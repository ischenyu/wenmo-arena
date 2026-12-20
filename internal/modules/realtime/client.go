package realtime

import (
	"encoding/json"
	"log"
	"sync"
	"time"

	"github.com/gorilla/websocket"

	"wenmo-arena/internal/models"
)

const (
	writeWait      = 10 * time.Second
	pongWait       = 75 * time.Second
	pingPeriod     = 25 * time.Second
	maxMessageSize = 64 * 1024
)

type outbound struct {
	messageType int
	data        []byte
}

type Client struct {
	hub  *Hub
	conn *websocket.Conn
	user models.User
	ip   string

	send      chan outbound
	done      chan struct{}
	closeOnce sync.Once
	goneOnce  sync.Once

	mu       sync.RWMutex
	roomCode string

	msgWindow   windowCounter
	voiceWindow windowCounter
	chatWindow  windowCounter
}

type windowCounter struct {
	start time.Time
	count int
}

func (w *windowCounter) allow(max int, window time.Duration) bool {
	now := time.Now()
	if w.start.IsZero() || now.Sub(w.start) >= window {
		w.start = now
		w.count = 0
	}
	if w.count >= max {
		return false
	}
	w.count++
	return true
}

func newClient(hub *Hub, conn *websocket.Conn, user models.User, ip string) *Client {
	return &Client{
		hub:  hub,
		conn: conn,
		user: user,
		ip:   ip,
		send: make(chan outbound, 256),
		done: make(chan struct{}),
	}
}

func (c *Client) RoomCode() string {
	c.mu.RLock()
	defer c.mu.RUnlock()
	return c.roomCode
}

func (c *Client) setRoomCode(code string) {
	c.mu.Lock()
	c.roomCode = code
	c.mu.Unlock()
}

func (c *Client) SendJSON(msgType string, payload any) {
	env := Envelope{Type: msgType, TS: nowMS()}
	if payload != nil {
		b, err := json.Marshal(payload)
		if err != nil {
			log.Printf("marshal ws payload: %v", err)
			return
		}
		env.Payload = b
	}
	data, err := json.Marshal(env)
	if err != nil {
		return
	}
	c.enqueue(websocket.TextMessage, data)
}

func (c *Client) sendError(code, message string) {
	c.SendJSON(TypeError, ErrorPayload{Code: code, Message: message})
}

func (c *Client) sendToast(level, message string) {
	c.SendJSON(TypeToast, ToastPayload{Level: level, Message: message})
}

func (c *Client) enqueue(messageType int, data []byte) {
	select {
	case <-c.done:
		return
	default:
	}
	select {
	case c.send <- outbound{messageType: messageType, data: data}:
	default:
		// 慢客户端不阻塞房间；语音帧直接丢弃，文本消息断开连接。
		if messageType == websocket.TextMessage {
			log.Printf("ws send buffer full, closing user %d", c.user.ID)
			c.Close("发送缓冲区已满")
		}
	}
}

func (c *Client) SendBinary(data []byte) {
	c.enqueue(websocket.BinaryMessage, data)
}

func (c *Client) SendRaw(data []byte) {
	c.enqueue(websocket.TextMessage, data)
}

func mustEnvelope(msgType string, payload any) []byte {
	env := Envelope{Type: msgType, TS: nowMS()}
	if payload != nil {
		b, err := json.Marshal(payload)
		if err != nil {
			return nil
		}
		env.Payload = b
	}
	data, err := json.Marshal(env)
	if err != nil {
		return nil
	}
	return data
}

func (c *Client) Close(reason string) { c.CloseWithCode(reason, websocket.CloseNormalClosure) }

func (c *Client) CloseWithCode(reason string, code int) {
	c.closeOnce.Do(func() {
		close(c.done)
		if reason != "" {
			_ = c.conn.WriteControl(websocket.CloseMessage,
				websocket.FormatCloseMessage(code, reason),
				time.Now().Add(time.Second))
		}
		_ = c.conn.Close()
	})
}

func (c *Client) ReadPump() {
	defer func() {
		c.Close("")
		c.goneOnce.Do(func() { c.hub.onDisconnect(c) })
	}()
	c.conn.SetReadLimit(maxMessageSize)
	_ = c.conn.SetReadDeadline(time.Now().Add(pongWait))
	c.conn.SetPongHandler(func(string) error {
		_ = c.conn.SetReadDeadline(time.Now().Add(pongWait))
		return nil
	})
	for {
		mt, data, err := c.conn.ReadMessage()
		if err != nil {
			if websocket.IsUnexpectedCloseError(err, websocket.CloseGoingAway, websocket.CloseNormalClosure, websocket.CloseAbnormalClosure) {
				log.Printf("ws read user=%d: %v", c.user.ID, err)
			}
			return
		}
		_ = c.conn.SetReadDeadline(time.Now().Add(pongWait))
		switch mt {
		case websocket.BinaryMessage:
			if !c.voiceWindow.allow(70, time.Second) {
				continue
			}
			c.hub.handleVoiceFrame(c, data)
		case websocket.TextMessage:
			if !c.loadTestExempt() && !c.msgWindow.allow(80, 2*time.Second) {
				c.sendError("rate_limit", "操作过于频繁，请稍后再试")
				continue
			}
			c.handleText(data)
		}
	}
}

func (c *Client) handleText(data []byte) {
	var env Envelope
	if err := json.Unmarshal(data, &env); err != nil {
		c.sendError("bad_message", "消息格式不正确")
		return
	}
	c.hub.handleMessage(c, &env)
}

func (c *Client) WritePump() {
	ticker := time.NewTicker(pingPeriod)
	defer func() {
		ticker.Stop()
		c.Close("")
	}()
	for {
		select {
		case <-c.done:
			return
		case out := <-c.send:
			_ = c.conn.SetWriteDeadline(time.Now().Add(writeWait))
			if err := c.conn.WriteMessage(out.messageType, out.data); err != nil {
				return
			}
		case <-ticker.C:
			_ = c.conn.SetWriteDeadline(time.Now().Add(writeWait))
			if err := c.conn.WriteMessage(websocket.PingMessage, nil); err != nil {
				return
			}
		}
	}
}

func (c *Client) loadTestExempt() bool {
	return c.hub != nil && c.hub.loadTestExempt(c.user.ID, c.user.Username, c.ip)
}

func (c *Client) checkChatRate() bool {
	if c.loadTestExempt() {
		return true
	}
	return c.chatWindow.allow(4, 2*time.Second)
}
