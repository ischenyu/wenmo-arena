package store

import (
	"context"
	"time"

	"wenmo-arena/internal/models"
)

const announcementColumns = `id, title, content, active, pinned, created_by, created_at, updated_at`

func scanAnnouncement(row interface{ Scan(...any) error }) (models.Announcement, error) {
	var a models.Announcement
	err := row.Scan(&a.ID, &a.Title, &a.Content, &a.Active, &a.Pinned, &a.CreatedBy, &a.CreatedAt, &a.UpdatedAt)
	return a, err
}

func (s *Store) Announcements(ctx context.Context, activeOnly bool, limit int) ([]models.Announcement, error) {
	if limit < 1 || limit > 100 {
		limit = 10
	}
	where := ""
	if activeOnly {
		where = "WHERE active=true"
	}
	rows, err := s.Pool.Query(ctx, `SELECT `+announcementColumns+` FROM announcements `+where+`
		ORDER BY pinned DESC, created_at DESC LIMIT $1`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]models.Announcement, 0, limit)
	for rows.Next() {
		a, err := scanAnnouncement(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, a)
	}
	return out, rows.Err()
}

func (s *Store) CreateAnnouncement(ctx context.Context, title, content string, active, pinned bool, createdBy int64) (models.Announcement, error) {
	a, err := scanAnnouncement(s.Pool.QueryRow(ctx, `INSERT INTO announcements(title,content,active,pinned,created_by)
		VALUES($1,$2,$3,$4,$5) RETURNING `+announcementColumns, title, content, active, pinned, createdBy))
	return a, err
}

func (s *Store) UpdateAnnouncement(ctx context.Context, id int64, title, content string, active, pinned bool) (models.Announcement, error) {
	a, err := scanAnnouncement(s.Pool.QueryRow(ctx, `UPDATE announcements SET title=$2,content=$3,active=$4,pinned=$5,updated_at=now()
		WHERE id=$1 RETURNING `+announcementColumns, id, title, content, active, pinned))
	return a, mapErr(err)
}

func (s *Store) DeleteAnnouncement(ctx context.Context, id int64) error {
	tag, err := s.Pool.Exec(ctx, `DELETE FROM announcements WHERE id=$1`, id)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return ErrNotFound
	}
	return nil
}

func (s *Store) CleanupPasswordResets(ctx context.Context) error {
	_, err := s.Pool.Exec(ctx, `DELETE FROM password_resets WHERE created_at < now() - interval '2 days'`)
	return err
}

func (s *Store) CreateEmailVerification(ctx context.Context, id string, userID int64, email, codeHash, tokenHash string, expiresAt time.Time) error {
	_, err := s.Pool.Exec(ctx, `INSERT INTO email_verifications
		(id,user_id,email,code_hash,token_hash,expires_at) VALUES($1,$2,$3,$4,$5,$6)`,
		id, userID, email, codeHash, tokenHash, expiresAt)
	return err
}

func (s *Store) VerifyEmailToken(ctx context.Context, tokenHash string) (string, error) {
	tx, err := s.Pool.Begin(ctx)
	if err != nil {
		return "", err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	var userID int64
	var email string
	err = tx.QueryRow(ctx, `SELECT user_id,email FROM email_verifications
		WHERE token_hash=$1 AND used_at IS NULL AND expires_at > now() FOR UPDATE`, tokenHash).Scan(&userID, &email)
	if err != nil {
		return "", mapErr(err)
	}
	tag, err := tx.Exec(ctx, `UPDATE users SET email_verified_at=now()
		WHERE id=$1 AND lower(email)=lower($2)`, userID, email)
	if err != nil {
		return "", err
	}
	if tag.RowsAffected() == 0 {
		return "", ErrNotFound
	}
	if _, err := tx.Exec(ctx, `UPDATE email_verifications SET used_at=now() WHERE token_hash=$1`, tokenHash); err != nil {
		return "", err
	}
	if err := tx.Commit(ctx); err != nil {
		return "", err
	}
	return email, nil
}

func (s *Store) VerifyEmailCode(ctx context.Context, email, codeHash string) (bool, error) {
	tx, err := s.Pool.Begin(ctx)
	if err != nil {
		return false, err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	var id string
	var userID int64
	var storedHash string
	var attempts int
	err = tx.QueryRow(ctx, `SELECT id,user_id,code_hash,attempts FROM email_verifications
		WHERE lower(email)=lower($1) AND used_at IS NULL AND expires_at > now()
		ORDER BY created_at DESC LIMIT 1 FOR UPDATE`, email).Scan(&id, &userID, &storedHash, &attempts)
	if err != nil {
		return false, mapErr(err)
	}
	if attempts >= 10 {
		return false, nil
	}
	if _, err := tx.Exec(ctx, `UPDATE email_verifications SET attempts=attempts+1 WHERE id=$1`, id); err != nil {
		return false, err
	}
	if storedHash != codeHash {
		_ = tx.Commit(ctx)
		return false, nil
	}
	if _, err := tx.Exec(ctx, `UPDATE users SET email_verified_at=now() WHERE id=$1 AND lower(email)=lower($2)`, userID, email); err != nil {
		return false, err
	}
	if _, err := tx.Exec(ctx, `UPDATE email_verifications SET used_at=now() WHERE id=$1`, id); err != nil {
		return false, err
	}
	if err := tx.Commit(ctx); err != nil {
		return false, err
	}
	return true, nil
}

func (s *Store) CleanupEmailVerifications(ctx context.Context) error {
	_, err := s.Pool.Exec(ctx, `DELETE FROM email_verifications WHERE created_at < now() - interval '2 days'`)
	return err
}
