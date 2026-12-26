package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"hash/fnv"
	"strings"

	"gorm.io/gorm"

	"wenmo-arena/internal/models"
)

// ErrOAuthUnlinked means the provider identity belongs to no existing game
// account and automatic registration is disabled.
var ErrOAuthUnlinked = errors.New("OAuth 账号尚未关联本站账号")

// OAuthLoginParams describes one verified OAuth callback.
type OAuthLoginParams struct {
	Issuer        string
	Subject       string
	Email         string
	EmailVerified bool
	AutoRegister  bool
	Username      string
	Nickname      string
	PasswordHash  string
}

// OAuthLoginResult reports whether an existing identity was used, an existing
// account was linked by verified email, or a new account was provisioned.
type OAuthLoginResult struct {
	User    models.User
	Created bool
	Linked  bool
}

// ResolveOAuthLogin finds the local account for an external identity. When the
// identity is new, it may link to an account with the same verified email.
// Automatic account creation is opt-in so OAuth cannot silently create users.
func (s *Store) ResolveOAuthLogin(ctx context.Context, p OAuthLoginParams) (OAuthLoginResult, error) {
	p.Email = strings.TrimSpace(p.Email)
	p.Username = strings.TrimSpace(p.Username)
	p.Nickname = strings.TrimSpace(p.Nickname)
	p.Issuer = strings.TrimSpace(p.Issuer)
	p.Subject = strings.TrimSpace(p.Subject)
	if p.Issuer == "" || p.Subject == "" {
		return OAuthLoginResult{}, ErrOAuthUnlinked
	}

	var result OAuthLoginResult
	err := s.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		// Serialize concurrent callbacks for the same external identity.
		if err := tx.Exec("SELECT pg_advisory_xact_lock(?)", oauthLockKey(p.Issuer, p.Subject)).Error; err != nil {
			return err
		}

		var userID int64
		err := tx.Raw(`SELECT user_id FROM oauth_identities WHERE issuer=? AND subject=?`,
			p.Issuer, p.Subject).Row().Scan(&userID)
		switch {
		case err == nil:
			u, err := scanUser(tx.Raw(`SELECT `+userColumns+` FROM users WHERE id=?`, userID).Row())
			if err != nil {
				return mapErr(err)
			}
			result.User = u
			return nil
		case errors.Is(err, sql.ErrNoRows):
		default:
			return err
		}

		// Only a provider-verified email may link to an existing account. The
		// local side must have a verified email too, otherwise an attacker could
		// pre-bind a victim's address and later take over the account.
		if p.EmailVerified && p.Email != "" {
			var linkedID int64
			err := tx.Raw(`SELECT id FROM users
				WHERE lower(email)=lower(?) AND email_verified_at IS NOT NULL AND is_guest=false
				FOR UPDATE`, p.Email).Row().Scan(&linkedID)
			switch {
			case err == nil:
				if err := insertOAuthIdentity(tx, linkedID, p); err != nil {
					return err
				}
				u, err := scanUser(tx.Raw(`SELECT `+userColumns+` FROM users WHERE id=?`, linkedID).Row())
				if err != nil {
					return mapErr(err)
				}
				result.User = u
				result.Linked = true
				return nil
			case errors.Is(err, sql.ErrNoRows):
			default:
				return err
			}
		}

		if !p.AutoRegister {
			return ErrOAuthUnlinked
		}
		if p.PasswordHash == "" || p.Username == "" {
			return fmt.Errorf("OAuth 自动注册参数不完整")
		}

		email := p.Email
		if email != "" {
			var existingEmailID int64
			err := tx.Raw(`SELECT id FROM users WHERE lower(email)=lower(?) FOR UPDATE`, email).
				Row().Scan(&existingEmailID)
			switch {
			case err == nil:
				// The address belongs to an unverified local account. Creating
				// another user with it would violate the unique email index; use
				// the OAuth account without an email instead of taking it over.
				email = ""
			case errors.Is(err, sql.ErrNoRows):
			default:
				return err
			}
		}
		emailVerified := email != "" && p.EmailVerified
		u, err := createOAuthUser(tx, p, email, emailVerified)
		if err != nil {
			return err
		}
		if err := insertOAuthIdentity(tx, u.ID, p); err != nil {
			return err
		}
		result.User = u
		result.Created = true
		return nil
	})
	return result, err
}

// TouchOAuthIdentity records a successful OAuth login and refreshes the email
// stored on the identity mapping.
func (s *Store) TouchOAuthIdentity(ctx context.Context, issuer, subject, email string) error {
	_, err := s.exec(ctx, `UPDATE oauth_identities
		SET last_login_at=now(), email=CASE WHEN $3 <> '' THEN $3 ELSE email END
		WHERE issuer=$1 AND subject=$2`, issuer, subject, email)
	return err
}

func insertOAuthIdentity(tx *gorm.DB, userID int64, p OAuthLoginParams) error {
	return tx.Exec(`INSERT INTO oauth_identities(user_id,issuer,subject,email)
		VALUES(?,?,?,?)
		ON CONFLICT (issuer,subject) DO UPDATE
		SET user_id=EXCLUDED.user_id, email=EXCLUDED.email, last_login_at=now()`,
		userID, p.Issuer, p.Subject, p.Email).Error
}

func createOAuthUser(tx *gorm.DB, p OAuthLoginParams, email string, emailVerified bool) (models.User, error) {
	base := p.Username
	if base == "" {
		base = "oauth_user"
	}
	for attempt := 0; attempt < 50; attempt++ {
		candidate := oauthUsernameAttempt(base, attempt)
		u, err := scanUser(tx.Raw(`INSERT INTO users(username,nickname,password_hash,email,email_verified_at)
			VALUES(?,?,?,NULLIF(?,''),CASE WHEN ? THEN now() ELSE NULL END)
			ON CONFLICT DO NOTHING
			RETURNING `+userColumns,
			candidate, p.Nickname, p.PasswordHash, email, emailVerified).Row())
		if err == nil {
			return u, nil
		}
		if !errors.Is(err, sql.ErrNoRows) {
			return models.User{}, err
		}
		// No row means either the username or (unlikely) the email raced with
		// another writer. Retry without the email once; otherwise advance the
		// numeric username suffix.
		if email != "" {
			var usernameExists bool
			if err := tx.Raw(`SELECT EXISTS(SELECT 1 FROM users WHERE username=?)`, candidate).
				Scan(&usernameExists).Error; err != nil {
				return models.User{}, err
			}
			if !usernameExists {
				email = ""
				emailVerified = false
				attempt--
				continue
			}
		}
	}
	return models.User{}, ErrConflict
}

func oauthUsernameAttempt(base string, attempt int) string {
	if attempt == 0 {
		return base
	}
	suffix := fmt.Sprintf("_%d", attempt+1)
	if len(base)+len(suffix) > 24 {
		base = base[:24-len(suffix)]
	}
	return base + suffix
}

func oauthLockKey(issuer, subject string) int64 {
	h := fnv.New64a()
	_, _ = h.Write([]byte(issuer))
	_, _ = h.Write([]byte{0})
	_, _ = h.Write([]byte(subject))
	return int64(h.Sum64())
}
