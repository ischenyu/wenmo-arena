package store

import (
	"context"
	"fmt"
	"strings"
	"time"

	"wenmo-arena/internal/models"
)

const userColumns = `id, username, nickname, role, status, avatar, background, last_ip, total_score, games_played, wins, created_at, last_login_at, is_guest, COALESCE(email,''), email_verified_at, ban_reason, banned_at`

func scanUser(row interface {
	Scan(dest ...any) error
}) (models.User, error) {
	var u models.User
	err := row.Scan(&u.ID, &u.Username, &u.Nickname, &u.Role, &u.Status, &u.Avatar, &u.Background,
		&u.LastIP, &u.TotalScore, &u.GamesPlayed, &u.Wins, &u.CreatedAt, &u.LastLoginAt, &u.IsGuest,
		&u.Email, &u.EmailVerified, &u.BanReason, &u.BannedAt)
	return u, err
}

func scanUserWithSecret(row interface {
	Scan(dest ...any) error
}) (models.UserWithSecret, error) {
	var u models.UserWithSecret
	err := row.Scan(&u.ID, &u.Username, &u.Nickname, &u.Role, &u.Status, &u.Avatar, &u.Background,
		&u.LastIP, &u.TotalScore, &u.GamesPlayed, &u.Wins, &u.CreatedAt, &u.LastLoginAt, &u.IsGuest,
		&u.Email, &u.EmailVerified, &u.BanReason, &u.BannedAt, &u.PasswordHash)
	return u, err
}

func (s *Store) CreateUser(ctx context.Context, username, nickname, passwordHash string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `INSERT INTO users(username, nickname, password_hash)
		VALUES($1,$2,$3) RETURNING `+userColumns, strings.ToLower(username), nickname, passwordHash))
	if IsUniqueViolation(err) {
		return models.User{}, ErrConflict
	}
	return u, err
}

func (s *Store) CreateGuestUser(ctx context.Context, username, nickname, passwordHash string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `INSERT INTO users(username, nickname, password_hash, is_guest)
		VALUES($1,$2,$3,true) RETURNING `+userColumns, strings.ToLower(username), nickname, passwordHash))
	if IsUniqueViolation(err) {
		return models.User{}, ErrConflict
	}
	return u, err
}

// CleanupGuests removes abandoned temporary accounts and their child rows.
func (s *Store) CleanupGuests(ctx context.Context) error {
	_, err := s.exec(ctx, `DELETE FROM users WHERE is_guest=true AND created_at < now() - interval '24 hours'`)
	return err
}

func (s *Store) GetUserByUsername(ctx context.Context, username string) (models.UserWithSecret, error) {
	u, err := scanUserWithSecret(s.queryRow(ctx, `SELECT `+userColumns+`, password_hash
		FROM users WHERE username=$1`, strings.ToLower(strings.TrimSpace(username))))
	return u, mapErr(err)
}

func (s *Store) GetUserByID(ctx context.Context, id int64) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `SELECT `+userColumns+` FROM users WHERE id=$1`, id))
	return u, mapErr(err)
}

func (s *Store) TouchLogin(ctx context.Context, id int64, ip string) error {
	_, err := s.exec(ctx, `UPDATE users SET last_login_at=now(), last_ip=$2 WHERE id=$1`, id, ip)
	return err
}

func (s *Store) SetUserIP(ctx context.Context, id int64, ip string) error {
	_, err := s.exec(ctx, `UPDATE users SET last_ip=$2 WHERE id=$1`, id, ip)
	return err
}

func (s *Store) UpdateProfile(ctx context.Context, id int64, nickname string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `UPDATE users SET nickname=$2 WHERE id=$1
		RETURNING `+userColumns, id, nickname))
	return u, mapErr(err)
}

func (s *Store) SetEmail(ctx context.Context, userID int64, email string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `UPDATE users SET email=NULLIF($2,''), email_verified_at=NULL WHERE id=$1
		RETURNING `+userColumns, userID, strings.ToLower(strings.TrimSpace(email))))
	if IsUniqueViolation(err) {
		return models.User{}, ErrConflict
	}
	return u, mapErr(err)
}

func (s *Store) GetUserIDByEmail(ctx context.Context, email string) (int64, error) {
	var id int64
	err := s.queryRow(ctx, `SELECT id FROM users WHERE lower(email)=lower($1) AND status='active' AND is_guest=false AND email_verified_at IS NOT NULL`, strings.TrimSpace(email)).Scan(&id)
	return id, mapErr(err)
}

func (s *Store) CreatePasswordReset(ctx context.Context, id string, userID int64, tokenHash string, expiresAt time.Time) error {
	_, err := s.exec(ctx, `INSERT INTO password_resets(id,user_id,token_hash,expires_at) VALUES($1,$2,$3,$4)`, id, userID, tokenHash, expiresAt)
	return err
}

// ResetPassword consumes a one-time reset token and updates the password.
func (s *Store) ResetPassword(ctx context.Context, tokenHash, passwordHash string) (int64, error) {
	tx := s.DB.WithContext(ctx).Begin()
	if tx.Error != nil {
		return 0, tx.Error
	}
	defer func() { _ = tx.Rollback() }()
	var userID int64
	err := tx.Raw(`SELECT user_id FROM password_resets
		WHERE token_hash=$1 AND used_at IS NULL AND expires_at > now() FOR UPDATE`, tokenHash).Row().Scan(&userID)
	if err != nil {
		return 0, mapErr(err)
	}
	if err := tx.Exec(`UPDATE users SET password_hash=$2 WHERE id=$1`, userID, passwordHash).Error; err != nil {
		return 0, err
	}
	if err := tx.Exec(`UPDATE password_resets SET used_at=now() WHERE token_hash=$1`, tokenHash).Error; err != nil {
		return 0, err
	}
	if err := tx.Commit().Error; err != nil {
		return 0, err
	}
	return userID, nil
}

func (s *Store) DisableUser(ctx context.Context, userID int64, reason string) error {
	_, err := s.exec(ctx, `UPDATE users SET status='disabled', ban_reason=$2, banned_at=now() WHERE id=$1 AND is_guest=false`, userID, reason)
	return err
}

func (s *Store) RecordSecurityEvent(ctx context.Context, userID *int64, kind, detail, ip string) error {
	_, err := s.exec(ctx, `INSERT INTO security_events(user_id,kind,detail,ip) VALUES($1,$2,$3,$4)`, userID, kind, detail, ip)
	return err
}

func (s *Store) SecurityEvents(ctx context.Context, limit int) ([]models.SecurityEvent, error) {
	if limit < 1 || limit > 100 {
		limit = 30
	}
	rows, err := s.query(ctx, `SELECT id,user_id,kind,detail,ip,created_at FROM security_events ORDER BY created_at DESC LIMIT $1`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]models.SecurityEvent, 0, limit)
	for rows.Next() {
		var e models.SecurityEvent
		if err := rows.Scan(&e.ID, &e.UserID, &e.Kind, &e.Detail, &e.IP, &e.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, e)
	}
	return out, rows.Err()
}

// SeedAdmin 在管理员不存在时创建默认管理员；不会覆盖已有密码。
func (s *Store) SeedAdmin(ctx context.Context, username, nickname, passwordHash string) (bool, error) {
	tag, err := s.exec(ctx, `INSERT INTO users(username, nickname, password_hash, role)
		VALUES($1,$2,$3,'admin') ON CONFLICT (username) DO NOTHING`,
		strings.ToLower(username), nickname, passwordHash)
	if err != nil {
		return false, err
	}
	if tag.RowsAffected() == 0 {
		return false, nil
	}
	return true, nil
}

func (s *Store) ListUsers(ctx context.Context, search string, page, pageSize int) (models.Page[models.User], error) {
	if page < 1 {
		page = 1
	}
	if pageSize < 1 || pageSize > 100 {
		pageSize = 20
	}
	where := "WHERE is_guest=false"
	args := []any{}
	if search = strings.TrimSpace(search); search != "" {
		args = append(args, "%"+search+"%")
		where += fmt.Sprintf(" AND (username ILIKE $%d OR nickname ILIKE $%d)", len(args), len(args))
	}
	var total int64
	if err := s.queryRow(ctx, "SELECT count(*) FROM users "+where, args...).Scan(&total); err != nil {
		return models.Page[models.User]{}, err
	}
	args = append(args, pageSize, (page-1)*pageSize)
	rows, err := s.query(ctx, "SELECT "+userColumns+" FROM users "+where+
		fmt.Sprintf(" ORDER BY id DESC LIMIT $%d OFFSET $%d", len(args)-1, len(args)), args...)
	if err != nil {
		return models.Page[models.User]{}, err
	}
	defer rows.Close()
	items := make([]models.User, 0, pageSize)
	for rows.Next() {
		u, err := scanUser(rows)
		if err != nil {
			return models.Page[models.User]{}, err
		}
		items = append(items, u)
	}
	return models.Page[models.User]{Items: items, Total: total, Page: page, PageSize: pageSize}, rows.Err()
}

func (s *Store) AdminUpdateUser(ctx context.Context, id int64, role, status string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `UPDATE users SET
		role=COALESCE(NULLIF($2,''), role),
		status=COALESCE(NULLIF($3,''), status),
		ban_reason=CASE WHEN $3='active' THEN '' ELSE ban_reason END,
		banned_at=CASE WHEN $3='active' THEN NULL ELSE banned_at END
		WHERE id=$1 RETURNING `+userColumns, id, role, status))
	return u, mapErr(err)
}

func (s *Store) Leaderboard(ctx context.Context, limit, minGames int) ([]models.LeaderboardEntry, error) {
	if limit < 1 || limit > 100 {
		limit = 20
	}
	if minGames < 1 {
		minGames = 5
	}
	// Ranking combines accumulated score and win rate:
	//   ranking_score = round(total_score * wins / games_played)
	// Only eligible games (minimum answered ratio) are counted. Accuracy and
	// net score remain secondary tie-breakers/audit fields.
	rows, err := s.query(ctx, `SELECT u.id, u.username, u.nickname, u.avatar, u.last_ip, u.total_score,
		u.games_played, u.wins,
		COALESCE(SUM(mp.correct_count),0)::bigint,
		COALESCE(SUM(mp.wrong_count),0)::bigint,
		CASE WHEN COALESCE(SUM(mp.correct_count),0)+COALESCE(SUM(mp.wrong_count),0) > 0
		     THEN ROUND(100.0 * COALESCE(SUM(mp.correct_count),0) /
		          (COALESCE(SUM(mp.correct_count),0)+COALESCE(SUM(mp.wrong_count),0)))::int
		     ELSE 0 END,
		COALESCE(ROUND(u.total_score * u.wins::numeric / NULLIF(u.games_played,0)),0)::bigint
		FROM users u
		JOIN match_players mp ON mp.user_id=u.id AND mp.eligible
		WHERE u.status='active' AND u.is_guest=false
		GROUP BY u.id, u.username, u.nickname, u.avatar, u.last_ip, u.total_score, u.games_played, u.wins
		HAVING COUNT(DISTINCT mp.match_id) >= $2
		ORDER BY
			COALESCE(u.total_score * u.wins::numeric / NULLIF(u.games_played,0),0) DESC,
			CASE WHEN COALESCE(SUM(mp.correct_count),0)+COALESCE(SUM(mp.wrong_count),0) > 0
			     THEN COALESCE(SUM(mp.correct_count),0)::float /
			          (COALESCE(SUM(mp.correct_count),0)+COALESCE(SUM(mp.wrong_count),0))
			     ELSE 0 END DESC,
			(COALESCE(SUM(mp.correct_count),0)-COALESCE(SUM(mp.wrong_count),0)) DESC,
			u.wins DESC, u.total_score DESC, u.id ASC
		LIMIT $1`, limit, minGames)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]models.LeaderboardEntry, 0, limit)
	i := 0
	for rows.Next() {
		i++
		var e models.LeaderboardEntry
		if err := rows.Scan(&e.UserID, &e.Username, &e.Nickname, &e.Avatar, &e.LastIP, &e.TotalScore,
			&e.GamesPlayed, &e.Wins, &e.CorrectCount, &e.WrongCount, &e.Accuracy, &e.RankingScore); err != nil {
			return nil, err
		}
		e.Rank = i
		e.NetScore = e.CorrectCount - e.WrongCount
		if e.GamesPlayed > 0 {
			e.WinRate = e.Wins * 100 / e.GamesPlayed
		}
		out = append(out, e)
	}
	return out, rows.Err()
}

func (s *Store) MatchHistory(ctx context.Context, userID int64, limit int) ([]models.MatchHistory, error) {
	if limit < 1 || limit > 100 {
		limit = 20
	}
	rows, err := s.query(ctx, `SELECT m.id, m.room_code, mp.score, mp.rank, mp.correct_count,
		m.question_count, (SELECT count(*) FROM match_players x WHERE x.match_id=m.id),
		m.started_at, m.ended_at
		FROM match_players mp JOIN matches m ON m.id=mp.match_id
		WHERE mp.user_id=$1 ORDER BY m.ended_at DESC LIMIT $2`, userID, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]models.MatchHistory, 0, limit)
	for rows.Next() {
		var m models.MatchHistory
		if err := rows.Scan(&m.ID, &m.RoomCode, &m.Score, &m.Rank, &m.CorrectCount,
			&m.QuestionCount, &m.Players, &m.StartedAt, &m.EndedAt); err != nil {
			return nil, err
		}
		out = append(out, m)
	}
	return out, rows.Err()
}

func (s *Store) AdminStats(ctx context.Context) (models.AdminStats, error) {
	var st models.AdminStats
	err := s.queryRow(ctx, `SELECT
		(SELECT count(*) FROM users WHERE is_guest=false),
		(SELECT count(*) FROM works),
		(SELECT count(*) FROM questions),
		(SELECT count(*) FROM matches),
		(SELECT count(*) FROM users WHERE is_guest=false AND last_login_at >= now() - interval '24 hours')`).
		Scan(&st.Users, &st.Works, &st.Questions, &st.Matches, &st.ActiveToday)
	return st, err
}

func (s *Store) UpdateAvatar(ctx context.Context, userID int64, avatar string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `UPDATE users SET avatar=$2 WHERE id=$1 RETURNING `+userColumns, userID, avatar))
	return u, mapErr(err)
}

func (s *Store) UpdateBackground(ctx context.Context, userID int64, background string) (models.User, error) {
	u, err := scanUser(s.queryRow(ctx, `UPDATE users SET background=$2 WHERE id=$1 RETURNING `+userColumns, userID, background))
	return u, mapErr(err)
}

func (s *Store) AddUserScore(ctx context.Context, userID int64, points int) error {
	if points == 0 {
		return nil
	}
	_, err := s.exec(ctx, `UPDATE users SET total_score=total_score+$2 WHERE id=$1 AND is_guest=false`, userID, points)
	return err
}
