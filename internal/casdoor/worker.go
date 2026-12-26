package casdoor

import (
	"context"
	"log"
	"time"

	"wenmo-arena/internal/store"
)

const (
	// RetryInterval is how often the local refresh job looks for work. Failed
	// users are delayed by the store query's backoff, successful jobs are removed.
	WorkerInterval = 5 * time.Second
	workerBatch    = 20
)

// Worker provisions queued game users into Casdoor. It runs in the game server
// so a registration or password reset never depends on Casdoor being reachable
// at that moment.
type Worker struct {
	store  *store.Store
	client *Client
}

func NewWorker(st *store.Store, client *Client) *Worker {
	return &Worker{store: st, client: client}
}

func (w *Worker) Run(ctx context.Context) {
	if w == nil || w.store == nil || w.client == nil || !w.client.Enabled() {
		return
	}
	ticker := time.NewTicker(WorkerInterval)
	defer ticker.Stop()
	for {
		w.process(ctx)
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
		}
	}
}

func (w *Worker) process(ctx context.Context) {
	ids, err := w.store.PendingCasdoorSync(ctx, workerBatch)
	if err != nil {
		log.Printf("casdoor sync: list pending: %v", err)
		return
	}
	for _, id := range ids {
		if ctx.Err() != nil {
			return
		}
		user, err := w.store.GetUserSecretByID(ctx, id)
		if err != nil {
			_ = w.store.FailCasdoorSync(ctx, id, "读取游戏用户失败: "+err.Error())
			continue
		}
		owner := w.client.cfg.Org
		spec := User{
			ID:            Subject(id),
			Owner:         owner,
			Name:          user.Username,
			DisplayName:   user.Nickname,
			Email:         user.Email,
			EmailVerified: user.EmailVerified != nil,
			PasswordHash:  user.PasswordHash,
		}
		userCtx, cancel := context.WithTimeout(ctx, requestTimeout)
		err = w.client.EnsureUser(userCtx, spec)
		cancel()
		if err != nil {
			log.Printf("casdoor sync: user=%d error: %v", id, err)
			_ = w.store.FailCasdoorSync(ctx, id, err.Error())
			continue
		}
		if err := w.store.CompleteCasdoorSync(ctx, id); err != nil {
			log.Printf("casdoor sync: user=%d complete: %v", id, err)
		}
	}
}

// Enqueue signals that a game user needs provisioning. It is called after a
// game account is created or its password hash changes.
func Enqueue(ctx context.Context, st *store.Store, userID int64) {
	if st == nil || userID <= 0 {
		return
	}
	if err := st.EnqueueCasdoorSync(ctx, userID); err != nil {
		log.Printf("casdoor sync: enqueue user=%d: %v", userID, err)
	}
}
