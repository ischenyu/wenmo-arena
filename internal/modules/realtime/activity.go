package realtime

import (
	"context"
	"log"
	"time"

	"wenmo-arena/internal/models"
)

func (h *Hub) recordActivity(c *Client, eventType, subject, mode string, detail map[string]any) {
	if h == nil || h.store == nil || c == nil {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	id := c.user.ID
	if err := h.store.RecordActivity(ctx, models.ActivityEvent{
		UserID: &id, EventType: eventType, Subject: subject, Mode: mode,
		Detail: detail, IP: c.ip,
	}); err != nil {
		log.Printf("record room activity %s: %v", eventType, err)
	}
}
