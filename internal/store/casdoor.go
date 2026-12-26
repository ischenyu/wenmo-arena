package store

import (
	"context"
	"database/sql"
	"errors"
	"strings"

	"wenmo-arena/internal/models"
)

// GetUserSecretByID is used by the background Casdoor sync worker, which needs
// the password hash in addition to the public user fields.
func (s *Store) GetUserSecretByID(ctx context.Context, id int64) (models.UserWithSecret, error) {
	u, err := scanUserWithSecret(s.queryRow(ctx, `SELECT `+userColumns+`, password_hash
		FROM users WHERE id=$1`, id))
	return u, mapErr(err)
}

// UpsertOAuthIdentity links one external identity to a game account. It is
// idempotent so re-running a sync never creates duplicate mappings.
func (s *Store) UpsertOAuthIdentity(ctx context.Context, userID int64, issuer, subject, email string) error {
	_, err := s.exec(ctx, `INSERT INTO oauth_identities(user_id,issuer,subject,email)
		VALUES($1,$2,$3,$4)
		ON CONFLICT (issuer,subject) DO UPDATE
		SET user_id=EXCLUDED.user_id,
		    email=CASE WHEN EXCLUDED.email <> '' THEN EXCLUDED.email ELSE oauth_identities.email END`,
		userID, issuer, subject, strings.TrimSpace(email))
	return err
}

// EnqueueCasdoorSync marks a game user for Casdoor provisioning. Re-enqueueing
// resets retry backoff, so a password change is picked up immediately.
func (s *Store) EnqueueCasdoorSync(ctx context.Context, userID int64) error {
	_, err := s.exec(ctx, `INSERT INTO casdoor_sync_jobs(user_id)
		VALUES($1)
		ON CONFLICT (user_id) DO UPDATE
		SET updated_at=now(), attempts=0, last_error='', last_attempt_at=NULL`, userID)
	return err
}

// PendingCasdoorSync returns due jobs. Failed jobs get a 15 second cooldown so
// a Casdoor outage does not turn into a tight retry loop.
func (s *Store) PendingCasdoorSync(ctx context.Context, limit int) ([]int64, error) {
	if limit < 1 || limit > 100 {
		limit = 20
	}
	rows, err := s.query(ctx, `SELECT user_id FROM casdoor_sync_jobs
		WHERE last_attempt_at IS NULL OR last_attempt_at < now() - interval '15 seconds'
		ORDER BY updated_at, user_id LIMIT $1`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	ids := make([]int64, 0, limit)
	for rows.Next() {
		var id int64
		if err := rows.Scan(&id); err != nil {
			return nil, err
		}
		ids = append(ids, id)
	}
	return ids, rows.Err()
}

func (s *Store) CompleteCasdoorSync(ctx context.Context, userID int64) error {
	_, err := s.exec(ctx, `DELETE FROM casdoor_sync_jobs WHERE user_id=$1`, userID)
	return err
}

func (s *Store) FailCasdoorSync(ctx context.Context, userID int64, message string) error {
	if len(message) > 500 {
		message = message[:500]
	}
	_, err := s.exec(ctx, `UPDATE casdoor_sync_jobs
		SET attempts=attempts+1, last_attempt_at=now(), last_error=$2, updated_at=now()
		WHERE user_id=$1`, userID, message)
	return err
}

// PendingCasdoorSyncCount is useful for health checks and manual diagnostics.
func (s *Store) PendingCasdoorSyncCount(ctx context.Context) (int64, error) {
	var count int64
	err := s.queryRow(ctx, `SELECT count(*) FROM casdoor_sync_jobs`).Scan(&count)
	if err != nil && !errors.Is(err, sql.ErrNoRows) {
		return 0, err
	}
	return count, err
}
