package store

import (
	"context"
	"database/sql"
	"encoding/json"
	"strconv"
	"strings"

	"wenmo-arena/internal/models"
)

func fmtArg(i int) string { return strconv.Itoa(i) }

// RecordActivity persists one player behavior event. Detail is stored as JSONB.
func (s *Store) RecordActivity(ctx context.Context, event models.ActivityEvent) error {
	detail := event.Detail
	if detail == nil {
		detail = map[string]any{}
	}
	raw, err := json.Marshal(detail)
	if err != nil {
		return err
	}
	return s.DB.WithContext(ctx).Exec(`INSERT INTO activity_events
		(user_id, event_type, mode, subject, question_id, correct, points, detail, ip)
		VALUES(?,?,?,?,?,?,?,?,?)`,
		event.UserID, event.EventType, event.Mode, event.Subject, event.QuestionID,
		event.Correct, event.Points, string(raw), event.IP).Error
}

func (s *Store) ActivityOverview(ctx context.Context) (models.ActivityOverview, error) {
	var out models.ActivityOverview
	err := s.DB.WithContext(ctx).Raw(`SELECT
		(SELECT count(*) FROM activity_events),
		(SELECT count(*) FROM activity_events WHERE created_at >= date_trunc('day', now())),
		(SELECT count(DISTINCT user_id) FROM activity_events WHERE user_id IS NOT NULL),
		(SELECT count(*) FROM activity_events WHERE event_type IN ('practice_answer','face_answer','room_answer')),
		(SELECT count(*) FROM activity_events WHERE event_type IN ('practice_answer','face_answer','room_answer') AND correct),
		(SELECT COALESCE(sum(points),0) FROM activity_events WHERE event_type IN ('practice_answer','face_answer','room_answer'))`).
		Row().Scan(&out.TotalEvents, &out.TodayEvents, &out.ActiveUsers, &out.TotalAnswers, &out.CorrectAnswers, &out.TotalPoints)
	if err != nil {
		return out, err
	}
	out.EventsByType = map[string]int64{}
	out.EventsByMode = map[string]int64{}
	rows, err := s.query(ctx, `SELECT event_type, count(*) FROM activity_events GROUP BY event_type`)
	if err != nil {
		return out, err
	}
	for rows.Next() {
		var key string
		var n int64
		if err := rows.Scan(&key, &n); err != nil {
			rows.Close()
			return out, err
		}
		out.EventsByType[key] = n
	}
	if err := rows.Err(); err != nil {
		rows.Close()
		return out, err
	}
	rows.Close()
	rows, err = s.query(ctx, `SELECT mode, count(*) FROM activity_events WHERE mode<>'' GROUP BY mode`)
	if err != nil {
		return out, err
	}
	defer rows.Close()
	for rows.Next() {
		var key string
		var n int64
		if err := rows.Scan(&key, &n); err != nil {
			return out, err
		}
		out.EventsByMode[key] = n
	}
	return out, rows.Err()
}

// ActivityPlayers returns per-player aggregate behavior, ordered by last action.
func (s *Store) ActivityPlayers(ctx context.Context, search string, page, pageSize int) (models.Page[models.PlayerActivitySummary], error) {
	if page < 1 {
		page = 1
	}
	if pageSize < 1 || pageSize > 100 {
		pageSize = 20
	}
	args := []any{}
	where := "WHERE ae.user_id IS NOT NULL"
	if search = strings.TrimSpace(search); search != "" {
		args = append(args, "%"+search+"%")
		where += " AND (u.username ILIKE $1 OR u.nickname ILIKE $1)"
	}
	var total int64
	if err := s.queryRow(ctx, `SELECT count(*) FROM (
		SELECT ae.user_id FROM activity_events ae JOIN users u ON u.id=ae.user_id `+where+` GROUP BY ae.user_id
	) t`, args...).Scan(&total); err != nil {
		return models.Page[models.PlayerActivitySummary]{}, err
	}
	args = append(args, pageSize, (page-1)*pageSize)
	rows, err := s.query(ctx, `SELECT u.id, u.username, u.nickname, u.avatar, u.is_guest,
		count(ae.id),
		count(*) FILTER (WHERE ae.event_type='practice_answer'),
		count(*) FILTER (WHERE ae.event_type='face_answer'),
		count(*) FILTER (WHERE ae.event_type='room_answer'),
		count(*) FILTER (WHERE ae.event_type IN ('practice_answer','face_answer','room_answer') AND ae.correct),
		count(*) FILTER (WHERE ae.event_type IN ('practice_answer','face_answer','room_answer') AND ae.correct=false),
		COALESCE(sum(ae.points),0),
		COALESCE((array_agg(ae.event_type ORDER BY ae.created_at DESC))[1],''),
		max(ae.created_at)
		FROM activity_events ae JOIN users u ON u.id=ae.user_id `+where+`
		GROUP BY u.id, u.username, u.nickname, u.avatar, u.is_guest
		ORDER BY max(ae.created_at) DESC
		LIMIT $`+fmtArg(len(args)-1)+` OFFSET $`+fmtArg(len(args))+``, args...)
	if err != nil {
		return models.Page[models.PlayerActivitySummary]{}, err
	}
	defer rows.Close()
	items := make([]models.PlayerActivitySummary, 0, pageSize)
	for rows.Next() {
		var p models.PlayerActivitySummary
		var last sql.NullTime
		if err := rows.Scan(&p.UserID, &p.Username, &p.Nickname, &p.Avatar, &p.IsGuest,
			&p.Events, &p.PracticeAnswers, &p.FaceAnswers, &p.RoomAnswers,
			&p.Correct, &p.Wrong, &p.Points, &p.LastEvent, &last); err != nil {
			return models.Page[models.PlayerActivitySummary]{}, err
		}
		if last.Valid {
			p.LastActiveAt = &last.Time
		}
		items = append(items, p)
	}
	return models.Page[models.PlayerActivitySummary]{Items: items, Total: total, Page: page, PageSize: pageSize}, rows.Err()
}

// PlayerActivity returns one player's aggregates and recent action timeline.
func (s *Store) PlayerActivity(ctx context.Context, userID int64, limit int) (models.PlayerActivityDetail, error) {
	if limit < 1 || limit > 500 {
		limit = 100
	}
	var out models.PlayerActivityDetail
	var last sql.NullTime
	row := s.queryRow(ctx, `SELECT u.id, u.username, u.nickname, u.avatar, u.is_guest,
		count(ae.id),
		count(*) FILTER (WHERE ae.event_type='practice_answer'),
		count(*) FILTER (WHERE ae.event_type='face_answer'),
		count(*) FILTER (WHERE ae.event_type='room_answer'),
		count(*) FILTER (WHERE ae.event_type IN ('practice_answer','face_answer','room_answer') AND ae.correct),
		count(*) FILTER (WHERE ae.event_type IN ('practice_answer','face_answer','room_answer') AND ae.correct=false),
		COALESCE(sum(ae.points),0),
		COALESCE((array_agg(ae.event_type ORDER BY ae.created_at DESC))[1],''),
		max(ae.created_at)
		FROM users u LEFT JOIN activity_events ae ON ae.user_id=u.id
		WHERE u.id=$1 GROUP BY u.id, u.username, u.nickname, u.avatar, u.is_guest`, userID)
	if err := row.Scan(&out.Summary.UserID, &out.Summary.Username, &out.Summary.Nickname,
		&out.Summary.Avatar, &out.Summary.IsGuest, &out.Summary.Events,
		&out.Summary.PracticeAnswers, &out.Summary.FaceAnswers, &out.Summary.RoomAnswers,
		&out.Summary.Correct, &out.Summary.Wrong, &out.Summary.Points,
		&out.Summary.LastEvent, &last); err != nil {
		return out, mapErr(err)
	}
	if last.Valid {
		out.Summary.LastActiveAt = &last.Time
	}
	out.EventCounts = map[string]int64{}
	countRows, err := s.query(ctx, `SELECT event_type,count(*) FROM activity_events WHERE user_id=$1 GROUP BY event_type ORDER BY count(*) DESC`, userID)
	if err != nil {
		return out, err
	}
	for countRows.Next() {
		var key string
		var n int64
		if err := countRows.Scan(&key, &n); err != nil {
			countRows.Close()
			return out, err
		}
		out.EventCounts[key] = n
	}
	if err := countRows.Err(); err != nil {
		countRows.Close()
		return out, err
	}
	countRows.Close()
	eventRows, err := s.query(ctx, `SELECT id,user_id,event_type,mode,subject,question_id,correct,points,detail,ip,created_at
		FROM activity_events WHERE user_id=$1 ORDER BY created_at DESC LIMIT $2`, userID, limit)
	if err != nil {
		return out, err
	}
	defer eventRows.Close()
	out.Timeline = make([]models.ActivityEvent, 0, limit)
	for eventRows.Next() {
		var e models.ActivityEvent
		var raw []byte
		if err := eventRows.Scan(&e.ID, &e.UserID, &e.EventType, &e.Mode, &e.Subject, &e.QuestionID,
			&e.Correct, &e.Points, &raw, &e.IP, &e.CreatedAt); err != nil {
			return out, err
		}
		if len(raw) > 0 {
			_ = json.Unmarshal(raw, &e.Detail)
		}
		out.Timeline = append(out.Timeline, e)
	}
	return out, eventRows.Err()
}
