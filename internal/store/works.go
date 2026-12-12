package store

import (
	"context"
	"crypto/sha1"
	"encoding/hex"
	"fmt"
	"strings"

	"wenmo-arena/internal/models"
)

const workColumns = `w.id, w.title, COALESCE(w.subject,'chinese'), COALESCE(w.book,''), COALESCE(w.unit,''),
	COALESCE(w.level_rank,0), COALESCE(w.level_name,''),
	COALESCE(w.description,''), COALESCE(w.source,'imported'), COALESCE(w.status,'published'),
	COALESCE(w.difficulty,2), COALESCE(w.question_count,0), w.created_by,
	COALESCE(w.imported_at, now()), COALESCE(w.updated_at, now())`

const workReturnColumns = `id, title, COALESCE(subject,'chinese'), COALESCE(book,''), COALESCE(unit,''),
	COALESCE(level_rank,0), COALESCE(level_name,''),
	COALESCE(description,''), COALESCE(source,'imported'), COALESCE(status,'published'),
	COALESCE(difficulty,2), COALESCE(question_count,0), created_by,
	COALESCE(imported_at, now()), COALESCE(updated_at, now())`

func scanWork(row interface {
	Scan(dest ...any) error
}) (models.Work, error) {
	var w models.Work
	err := row.Scan(&w.ID, &w.Title, &w.Subject, &w.Book, &w.Unit, &w.LevelRank, &w.LevelName,
		&w.Description, &w.Source, &w.Status, &w.Difficulty, &w.QuestionCount, &w.CreatedBy,
		&w.ImportedAt, &w.UpdatedAt)
	return w, err
}

func workFingerprint(title, book string) string {
	sum := sha1.Sum([]byte(title + "|" + book))
	return hex.EncodeToString(sum[:])
}

func (s *Store) ListWorks(ctx context.Context, f models.WorkFilter) (models.Page[models.Work], error) {
	if f.Page < 1 {
		f.Page = 1
	}
	if f.PageSize < 1 || f.PageSize > 100 {
		f.PageSize = 20
	}
	args := []any{}
	conds := []string{"1=1"}
	if f.Status != "all" {
		if f.Status == "" {
			f.Status = "published"
		}
		args = append(args, f.Status)
		conds = append(conds, fmt.Sprintf("COALESCE(w.status,'published')=$%d", len(args)))
	}
	if search := strings.TrimSpace(f.Search); search != "" {
		args = append(args, "%"+search+"%")
		conds = append(conds, fmt.Sprintf("(w.title ILIKE $%d OR COALESCE(w.description,'') ILIKE $%d OR COALESCE(w.book,'') ILIKE $%d)", len(args), len(args), len(args)))
	}
	if subject := strings.TrimSpace(f.Subject); subject != "" {
		args = append(args, subject)
		conds = append(conds, fmt.Sprintf("COALESCE(w.subject,'chinese')=$%d", len(args)))
	}
	if f.MaxLevel > 0 {
		args = append(args, f.MaxLevel)
		conds = append(conds, fmt.Sprintf("COALESCE(w.level_rank,0) <= $%d", len(args)))
	}
	if f.Book != "" {
		if f.Book == "未分册" {
			conds = append(conds, "COALESCE(NULLIF(w.book,''),'未分册')='未分册'")
		} else {
			args = append(args, f.Book)
			conds = append(conds, fmt.Sprintf("w.book=$%d", len(args)))
		}
	}
	if f.Unit != "" {
		args = append(args, f.Unit)
		conds = append(conds, fmt.Sprintf("w.unit=$%d", len(args)))
	}
	where := " WHERE " + strings.Join(conds, " AND ")
	var total int64
	if err := s.Pool.QueryRow(ctx, "SELECT count(*) FROM works w"+where, args...).Scan(&total); err != nil {
		return models.Page[models.Work]{}, err
	}
	args = append(args, f.PageSize, (f.Page-1)*f.PageSize)
	rows, err := s.Pool.Query(ctx, "SELECT "+workColumns+" FROM works w"+where+
		fmt.Sprintf(" ORDER BY COALESCE(w.subject,'chinese'), COALESCE(w.level_rank,0), COALESCE(w.book,''), COALESCE(w.unit,''), w.title LIMIT $%d OFFSET $%d", len(args)-1, len(args)), args...)
	if err != nil {
		return models.Page[models.Work]{}, err
	}
	defer rows.Close()
	items := make([]models.Work, 0, f.PageSize)
	for rows.Next() {
		w, err := scanWork(rows)
		if err != nil {
			return models.Page[models.Work]{}, err
		}
		items = append(items, w)
	}
	return models.Page[models.Work]{Items: items, Total: total, Page: f.Page, PageSize: f.PageSize}, rows.Err()
}

func (s *Store) GetWork(ctx context.Context, id int64) (models.Work, error) {
	w, err := scanWork(s.Pool.QueryRow(ctx, "SELECT "+workColumns+" FROM works w WHERE w.id=$1", id))
	return w, mapErr(err)
}

func (s *Store) CreateWork(ctx context.Context, w models.Work, createdBy int64) (models.Work, error) {
	if w.Status == "" {
		w.Status = "published"
	}
	if w.Source == "" {
		w.Source = "custom"
	}
	if w.Subject == "" {
		w.Subject = "chinese"
	}
	if w.LevelRank < 0 {
		w.LevelRank = 0
	}
	if w.Difficulty < 1 || w.Difficulty > 3 {
		w.Difficulty = 2
	}
	out, err := scanWork(s.Pool.QueryRow(ctx, `INSERT INTO works
		(title, subject, book, unit, level_rank, level_name, description, fingerprint, difficulty, status, source, created_by, updated_at)
		VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,now())
		RETURNING `+workReturnColumns,
		w.Title, w.Subject, nullIfEmpty(w.Book), nullIfEmpty(w.Unit), w.LevelRank, w.LevelName,
		w.Description, workFingerprint(w.Title, w.Book), w.Difficulty, w.Status, w.Source, createdBy))
	if IsUniqueViolation(err) {
		return models.Work{}, ErrConflict
	}
	return out, err
}

func (s *Store) UpdateWork(ctx context.Context, id int64, w models.Work) (models.Work, error) {
	if w.Status == "" {
		w.Status = "published"
	}
	if w.Difficulty < 1 || w.Difficulty > 3 {
		w.Difficulty = 2
	}
	// 管理端旧表单没有科目字段时，保留作品原有科目/等级，避免把英语作品改成语文。
	out, err := scanWork(s.Pool.QueryRow(ctx, `UPDATE works SET
		title=$2,
		subject=COALESCE(NULLIF($3,''), subject),
		book=$4, unit=$5,
		level_rank=CASE WHEN NULLIF($3,'') IS NULL THEN level_rank ELSE $6 END,
		level_name=CASE WHEN NULLIF($3,'') IS NULL THEN level_name ELSE $7 END,
		description=$8, fingerprint=$9, difficulty=$10, status=$11, updated_at=now()
		WHERE id=$1 RETURNING `+workReturnColumns,
		id, w.Title, w.Subject, nullIfEmpty(w.Book), nullIfEmpty(w.Unit), w.LevelRank, w.LevelName,
		w.Description, workFingerprint(w.Title, w.Book), w.Difficulty, w.Status))
	if IsUniqueViolation(err) {
		return models.Work{}, ErrConflict
	}
	return out, mapErr(err)
}

func (s *Store) DeleteWork(ctx context.Context, id int64) error {
	tag, err := s.Pool.Exec(ctx, "DELETE FROM works WHERE id=$1", id)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return ErrNotFound
	}
	return nil
}

func (s *Store) RefreshWorkCount(ctx context.Context, workID int64) error {
	_, err := s.Pool.Exec(ctx, `UPDATE works SET question_count=(SELECT count(*) FROM questions WHERE work_id=$1), updated_at=now() WHERE id=$1`, workID)
	return err
}

func (s *Store) Books(ctx context.Context, subject string, maxLevel int) ([]models.BookSummary, error) {
	where := "WHERE COALESCE(status,'published')='published'"
	args := []any{}
	if subject = strings.TrimSpace(subject); subject != "" {
		args = append(args, subject)
		where += fmt.Sprintf(" AND COALESCE(subject,'chinese')=$%d", len(args))
	}
	if maxLevel > 0 {
		args = append(args, maxLevel)
		where += fmt.Sprintf(" AND COALESCE(level_rank,0) <= $%d", len(args))
	}
	rows, err := s.Pool.Query(ctx, `SELECT COALESCE(NULLIF(book,''),'未分册') AS book,
		count(*)::int, COALESCE(sum(question_count),0)::int
		FROM works `+where+`
		GROUP BY 1 ORDER BY 1`, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []models.BookSummary{}
	for rows.Next() {
		var b models.BookSummary
		if err := rows.Scan(&b.Book, &b.WorkCount, &b.QuestionCount); err != nil {
			return nil, err
		}
		out = append(out, b)
	}
	return out, rows.Err()
}

func (s *Store) Meta(ctx context.Context) (map[string]int64, error) {
	var works, questions, players, matches int64
	err := s.Pool.QueryRow(ctx, `SELECT
		(SELECT count(*) FROM works WHERE COALESCE(status,'published')='published'),
		(SELECT count(*) FROM questions WHERE COALESCE(status,'published')='published'),
		(SELECT count(*) FROM users WHERE status='active' AND is_guest=false),
		(SELECT count(*) FROM matches)`).Scan(&works, &questions, &players, &matches)
	return map[string]int64{
		"works": works, "questions": questions, "players": players, "matches": matches,
	}, err
}

func nullIfEmpty(v string) any {
	if strings.TrimSpace(v) == "" {
		return nil
	}
	return v
}
