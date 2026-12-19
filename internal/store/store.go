package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"io/fs"
	"sort"
	"strings"
	"time"

	"github.com/jackc/pgx/v5/pgconn"
	"gorm.io/driver/postgres"
	"gorm.io/gorm"
	"gorm.io/gorm/logger"

	"wenmo-arena/internal/config"
)

var (
	ErrNotFound = errors.New("资源不存在")
	ErrConflict = errors.New("数据冲突")
)

// Store keeps a GORM connection as the single database entry point. Existing
// queries use GORM's Raw/Exec API while new features can use models and
// transactions directly through DB.
type Store struct {
	DB *gorm.DB
}

func New(ctx context.Context, cfg *config.Config) (*Store, error) {
	db, err := gorm.Open(postgres.New(postgres.Config{
		DSN:                  cfg.DatabaseURL,
		PreferSimpleProtocol: true, // migration files contain multiple statements
	}), &gorm.Config{
		Logger: logger.Default.LogMode(logger.Warn),
	})
	if err != nil {
		return nil, fmt.Errorf("连接 PostgreSQL 失败: %w", err)
	}
	sqlDB, err := db.DB()
	if err != nil {
		return nil, fmt.Errorf("获取数据库连接池: %w", err)
	}
	sqlDB.SetMaxOpenConns(int(cfg.DBMaxConns))
	sqlDB.SetMaxIdleConns(4)
	sqlDB.SetConnMaxLifetime(30 * time.Minute)
	sqlDB.SetConnMaxIdleTime(10 * time.Minute)
	pingCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	if err := sqlDB.PingContext(pingCtx); err != nil {
		_ = sqlDB.Close()
		return nil, fmt.Errorf("连接 PostgreSQL 失败: %w", err)
	}
	return &Store{DB: db}, nil
}

func (s *Store) Close() {
	if s == nil || s.DB == nil {
		return
	}
	if sqlDB, err := s.DB.DB(); err == nil {
		_ = sqlDB.Close()
	}
}

func (s *Store) Health(ctx context.Context) error {
	var n int
	return s.DB.WithContext(ctx).Raw("SELECT 1").Scan(&n).Error
}

func (s *Store) query(ctx context.Context, query string, args ...any) (*sql.Rows, error) {
	return s.DB.WithContext(ctx).Raw(query, args...).Rows()
}

func (s *Store) queryRow(ctx context.Context, query string, args ...any) *sql.Row {
	return s.DB.WithContext(ctx).Raw(query, args...).Row()
}

type commandTag struct{ rows int64 }

func (t commandTag) RowsAffected() int64 { return t.rows }

func (s *Store) exec(ctx context.Context, query string, args ...any) (commandTag, error) {
	result := s.DB.WithContext(ctx).Exec(query, args...)
	return commandTag{rows: result.RowsAffected}, result.Error
}

// Migrate applies SQL files in name order inside one transaction. The advisory
// xact lock prevents concurrent instances from migrating simultaneously.
func (s *Store) Migrate(ctx context.Context, files fs.FS) error {
	entries, err := fs.ReadDir(files, ".")
	if err != nil {
		return err
	}
	names := make([]string, 0, len(entries))
	for _, e := range entries {
		if !e.IsDir() && strings.HasSuffix(e.Name(), ".sql") {
			names = append(names, e.Name())
		}
	}
	sort.Strings(names)

	return s.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		const lockKey int64 = 721026051 // "WENMO"
		if err := tx.Exec("SELECT pg_advisory_xact_lock(?)", lockKey).Error; err != nil {
			return fmt.Errorf("获取迁移锁: %w", err)
		}
		if err := tx.Exec(`CREATE TABLE IF NOT EXISTS schema_migrations (
			version TEXT PRIMARY KEY,
			applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
		)`).Error; err != nil {
			return fmt.Errorf("创建迁移记录表: %w", err)
		}
		for _, name := range names {
			var count int64
			if err := tx.Raw("SELECT count(*) FROM schema_migrations WHERE version = ?", name).Scan(&count).Error; err != nil {
				return err
			}
			if count > 0 {
				continue
			}
			body, err := fs.ReadFile(files, name)
			if err != nil {
				return err
			}
			// Migration files may contain comments and several statements. The
			// GORM postgres driver is configured with PreferSimpleProtocol.
			if err := tx.Exec(string(body)).Error; err != nil {
				return fmt.Errorf("执行迁移 %s: %w", name, err)
			}
			if err := tx.Exec("INSERT INTO schema_migrations(version) VALUES(?)", name).Error; err != nil {
				return err
			}
		}
		return nil
	})
}

func IsUniqueViolation(err error) bool {
	var pgErr *pgconn.PgError
	return errors.As(err, &pgErr) && pgErr.Code == "23505"
}

func IsForeignKeyViolation(err error) bool {
	var pgErr *pgconn.PgError
	return errors.As(err, &pgErr) && pgErr.Code == "23503"
}

func mapErr(err error) error {
	if err == nil {
		return nil
	}
	if errors.Is(err, gorm.ErrRecordNotFound) || errors.Is(err, sql.ErrNoRows) {
		return ErrNotFound
	}
	if IsUniqueViolation(err) {
		return ErrConflict
	}
	return err
}
