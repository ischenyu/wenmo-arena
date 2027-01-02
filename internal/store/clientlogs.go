package store

import (
	"context"
	"encoding/json"
	"fmt"
	"strings"
	"time"

	"wenmo-arena/internal/models"
)

const clientLogListColumns = `l.id, l.user_id, COALESCE(u.username, ''), COALESCE(u.nickname, ''),
	l.device_id, l.platform, l.app_version, l.os_version, l.device_model,
	l.level, l.kind, l.message, l.context, l.ip, l.ip_location, l.occurred_at, l.created_at`

const clientLogDetailColumns = `l.id, l.user_id, COALESCE(u.username, ''), COALESCE(u.nickname, ''),
	l.device_id, l.platform, l.app_version, l.os_version, l.device_model,
	l.level, l.kind, l.message, l.context, l.ip, l.ip_location, l.occurred_at,
	l.stack_trace, l.created_at`

type clientLogRow interface {
	Scan(dest ...any) error
}

func scanClientLog(row clientLogRow, withStack bool) (models.ClientErrorLog, error) {
	var item models.ClientErrorLog
	var rawContext []byte
	dest := []any{
		&item.ID, &item.UserID, &item.Username, &item.Nickname,
		&item.DeviceID, &item.Platform, &item.AppVersion, &item.OSVersion, &item.DeviceModel,
		&item.Level, &item.Kind, &item.Message, &rawContext, &item.IP, &item.IPLocation,
		&item.OccurredAt,
	}
	if withStack {
		dest = append(dest, &item.StackTrace, &item.CreatedAt)
	} else {
		dest = append(dest, &item.CreatedAt)
	}
	if err := row.Scan(dest...); err != nil {
		return item, err
	}
	if len(rawContext) > 0 {
		if err := json.Unmarshal(rawContext, &item.Context); err != nil {
			item.Context = nil
		}
	}
	return item, nil
}

// CreateClientErrorLog 写入一条客户端错误日志，返回新记录 ID。
func (s *Store) CreateClientErrorLog(ctx context.Context, log models.ClientErrorLog) (int64, error) {
	rawContext := "{}"
	if log.Context != nil {
		encoded, err := json.Marshal(log.Context)
		if err != nil {
			return 0, fmt.Errorf("编码错误上下文: %w", err)
		}
		rawContext = string(encoded)
	}
	var id int64
	err := s.queryRow(ctx, `INSERT INTO client_error_logs
		(user_id, device_id, platform, app_version, os_version, device_model,
		 level, kind, message, stack_trace, context, ip, ip_location, occurred_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11::jsonb,$12,$13,$14)
		RETURNING id`,
		log.UserID, log.DeviceID, log.Platform, log.AppVersion, log.OSVersion, log.DeviceModel,
		log.Level, log.Kind, log.Message, log.StackTrace, rawContext, log.IP, log.IPLocation, log.OccurredAt,
	).Scan(&id)
	if err != nil {
		return 0, err
	}
	return id, nil
}

// ListClientErrorLogs 分页查询客户端错误日志（不含堆栈，详情接口返回堆栈）。
func (s *Store) ListClientErrorLogs(ctx context.Context, filter models.ClientErrorLogFilter) (models.ClientErrorLogPage, error) {
	result := models.ClientErrorLogPage{
		Items:    make([]models.ClientErrorLog, 0),
		Page:     filter.Page,
		PageSize: filter.PageSize,
	}
	where := []string{"1=1"}
	args := make([]any, 0, 8)
	add := func(cond string, value any) {
		args = append(args, value)
		where = append(where, fmt.Sprintf(cond, len(args)))
	}
	if filter.Level != "" {
		add("l.level = $%d", filter.Level)
	}
	if filter.Platform != "" {
		add("l.platform = $%d", filter.Platform)
	}
	if filter.Days > 0 {
		add("l.created_at >= $%d", time.Now().AddDate(0, 0, -filter.Days))
	}
	if search := strings.TrimSpace(filter.Search); search != "" {
		args = append(args, "%"+search+"%")
		idx := len(args)
		where = append(where, fmt.Sprintf(
			"(l.message ILIKE $%d OR l.stack_trace ILIKE $%d OR l.device_model ILIKE $%d OR l.app_version ILIKE $%d OR l.device_id ILIKE $%d OR COALESCE(u.nickname, '') ILIKE $%d)",
			idx, idx, idx, idx, idx, idx,
		))
	}
	whereSQL := strings.Join(where, " AND ")

	if err := s.queryRow(ctx, `SELECT count(*)
		FROM client_error_logs l LEFT JOIN users u ON u.id = l.user_id
		WHERE `+whereSQL, args...).Scan(&result.Total); err != nil {
		return result, err
	}
	if err := s.queryRow(ctx, `SELECT count(*) FROM client_error_logs
		WHERE created_at >= now() - interval '24 hours'`).Scan(&result.Last24H); err != nil {
		return result, err
	}

	listArgs := append(append([]any{}, args...), filter.PageSize, (filter.Page-1)*filter.PageSize)
	limitIdx := len(listArgs) - 1
	rows, err := s.query(ctx, `SELECT `+clientLogListColumns+`
		FROM client_error_logs l LEFT JOIN users u ON u.id = l.user_id
		WHERE `+whereSQL+`
		ORDER BY l.created_at DESC, l.id DESC LIMIT $`+fmt.Sprint(limitIdx)+` OFFSET $`+fmt.Sprint(limitIdx+1), listArgs...)
	if err != nil {
		return result, err
	}
	defer rows.Close()
	for rows.Next() {
		item, err := scanClientLog(rows, false)
		if err != nil {
			return result, err
		}
		result.Items = append(result.Items, item)
	}
	return result, rows.Err()
}

// GetClientErrorLog 查询单条日志详情（含完整堆栈）。
func (s *Store) GetClientErrorLog(ctx context.Context, id int64) (models.ClientErrorLog, error) {
	row := s.queryRow(ctx, `SELECT `+clientLogDetailColumns+`
		FROM client_error_logs l LEFT JOIN users u ON u.id = l.user_id
		WHERE l.id = $1`, id)
	item, err := scanClientLog(row, true)
	return item, mapErr(err)
}

// DeleteClientErrorLog 删除单条日志。
func (s *Store) DeleteClientErrorLog(ctx context.Context, id int64) error {
	tag, err := s.exec(ctx, `DELETE FROM client_error_logs WHERE id = $1`, id)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return ErrNotFound
	}
	return nil
}

// PruneClientErrorLogs 清理超过保留期的日志。
func (s *Store) PruneClientErrorLogs(ctx context.Context, keepDays int) (int64, error) {
	if keepDays <= 0 {
		keepDays = 90
	}
	tag, err := s.exec(ctx, `DELETE FROM client_error_logs
		WHERE created_at < now() - ($1 * interval '1 day')`, keepDays)
	return tag.RowsAffected(), err
}
