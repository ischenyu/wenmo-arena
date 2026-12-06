package store

import (
	"context"
	"fmt"
	"strings"

	"wenmo-arena/internal/models"
)

const userColumns = `id, username, nickname, role, status, avatar, total_score, games_played, wins, created_at, last_login_at, is_guest`

func scanUser(row interface {
	Scan(dest ...any) error
}) (models.User, error) {
	var u models.User
	err := row.Scan(&u.ID, &u.Username, &u.Nickname, &u.Role, &u.Status, &u.Avatar,
		&u.TotalScore, &u.GamesPlayed, &u.Wins, &u.CreatedAt, &u.LastLoginAt, &u.IsGuest)
	return u, err
}

func scanUserWithSecret(row interface {
	Scan(dest ...any) error
}) (models.UserWithSecret, error) {
	var u models.UserWithSecret
	err := row.Scan(&u.ID, &u.Username, &u.Nickname, &u.Role, &u.Status, &u.Avatar,
		&u.TotalScore, &u.GamesPlayed, &u.Wins, &u.CreatedAt, &u.LastLoginAt, &u.IsGuest, &u.PasswordHash)
	return u, err
}

func (s *Store) CreateUser(ctx context.Context, username, nickname, passwordHash string) (models.User, error) {
	u, err := scanUser(s.Pool.QueryRow(ctx, `INSERT INTO users(username, nickname, password_hash)
		VALUES($1,$2,$3) RETURNING `+userColumns, strings.ToLower(username), nickname, passwordHash))
	if IsUniqueViolation(err) {
		return models.User{}, ErrConflict
	}
	return u, err
}

func (s *Store) CreateGuestUser(ctx context.Context, username, nickname, passwordHash string) (models.User, error) {
	u, err := scanUser(s.Pool.QueryRow(ctx, `INSERT INTO users(username, nickname, password_hash, is_guest)
		VALUES($1,$2,$3,true) RETURNING `+userColumns, strings.ToLower(username), nickname, passwordHash))
	if IsUniqueViolation(err) {
		return models.User{}, ErrConflict
	}
	return u, err
}

// CleanupGuests removes abandoned temporary accounts and their child rows.
func (s *Store) CleanupGuests(ctx context.Context) error {
	_, err := s.Pool.Exec(ctx, `DELETE FROM users WHERE is_guest=true AND created_at < now() - interval '24 hours'`)
	return err
}

func (s *Store) GetUserByUsername(ctx context.Context, username string) (models.UserWithSecret, error) {
	u, err := scanUserWithSecret(s.Pool.QueryRow(ctx, `SELECT `+userColumns+`, password_hash
		FROM users WHERE username=$1`, strings.ToLower(strings.TrimSpace(username))))
	return u, mapErr(err)
}

func (s *Store) GetUserByID(ctx context.Context, id int64) (models.User, error) {
	u, err := scanUser(s.Pool.QueryRow(ctx, `SELECT `+userColumns+` FROM users WHERE id=$1`, id))
	return u, mapErr(err)
}

func (s *Store) TouchLogin(ctx context.Context, id int64) error {
	_, err := s.Pool.Exec(ctx, `UPDATE users SET last_login_at=now() WHERE id=$1`, id)
	return err
}

func (s *Store) UpdateProfile(ctx context.Context, id int64, nickname, avatar string) (models.User, error) {
	u, err := scanUser(s.Pool.QueryRow(ctx, `UPDATE users SET nickname=$2, avatar=$3 WHERE id=$1
		RETURNING `+userColumns, id, nickname, avatar))
	return u, mapErr(err)
}

// SeedAdmin 在管理员不存在时创建默认管理员；不会覆盖已有密码。
func (s *Store) SeedAdmin(ctx context.Context, username, nickname, passwordHash string) (bool, error) {
	tag, err := s.Pool.Exec(ctx, `INSERT INTO users(username, nickname, password_hash, role)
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
	if err := s.Pool.QueryRow(ctx, "SELECT count(*) FROM users "+where, args...).Scan(&total); err != nil {
		return models.Page[models.User]{}, err
	}
	args = append(args, pageSize, (page-1)*pageSize)
	rows, err := s.Pool.Query(ctx, "SELECT "+userColumns+" FROM users "+where+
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
	u, err := scanUser(s.Pool.QueryRow(ctx, `UPDATE users SET
		role=COALESCE(NULLIF($2,''), role),
		status=COALESCE(NULLIF($3,''), status)
		WHERE id=$1 RETURNING `+userColumns, id, role, status))
	return u, mapErr(err)
}

func (s *Store) Leaderboard(ctx context.Context, limit int) ([]models.LeaderboardEntry, error) {
	if limit < 1 || limit > 100 {
		limit = 20
	}
	rows, err := s.Pool.Query(ctx, `SELECT id, username, nickname, avatar, total_score,
		games_played, wins FROM users
		WHERE status='active' AND is_guest=false AND games_played > 0
		ORDER BY total_score DESC, wins DESC, id ASC LIMIT $1`, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]models.LeaderboardEntry, 0, limit)
	i := 0
	for rows.Next() {
		i++
		var e models.LeaderboardEntry
		if err := rows.Scan(&e.UserID, &e.Username, &e.Nickname, &e.Avatar, &e.TotalScore,
			&e.GamesPlayed, &e.Wins); err != nil {
			return nil, err
		}
		e.Rank = i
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
	rows, err := s.Pool.Query(ctx, `SELECT m.id, m.room_code, mp.score, mp.rank, mp.correct_count,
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
	err := s.Pool.QueryRow(ctx, `SELECT
		(SELECT count(*) FROM users WHERE is_guest=false),
		(SELECT count(*) FROM works),
		(SELECT count(*) FROM questions),
		(SELECT count(*) FROM matches),
		(SELECT count(*) FROM users WHERE is_guest=false AND last_login_at >= now() - interval '24 hours')`).
		Scan(&st.Users, &st.Works, &st.Questions, &st.Matches, &st.ActiveToday)
	return st, err
}
