package store

import (
	"context"
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"strconv"
	"strings"

	"gorm.io/gorm"

	"wenmo-arena/internal/models"
)

const questionColumns = `q.id, q.work_id, COALESCE(w.title,''), COALESCE(w.book,''), q.seq,
	COALESCE(q.qtype,''), q.question,
	COALESCE(q.option_a,''), COALESCE(q.option_b,''), COALESCE(q.option_c,''), COALESCE(q.option_d,''),
	q.answer_index, COALESCE(q.answer_text,''), COALESCE(q.answer_accept,''), COALESCE(q.explanation,''),
	COALESCE(q.figure,''), COALESCE(q.option_figures,'[]'::jsonb)::text, COALESCE(q.hide_choice_text,false),
	COALESCE(q.difficulty,2), COALESCE(q.status,'published'), COALESCE(q.source,'imported'),
	q.created_by, COALESCE(q.imported_at, now()), COALESCE(q.updated_at, now())`

func scanQuestion(row interface {
	Scan(dest ...any) error
}) (models.Question, error) {
	var q models.Question
	var optionFigures string
	err := row.Scan(&q.ID, &q.WorkID, &q.WorkTitle, &q.Book, &q.Seq, &q.QType, &q.Question,
		&q.Options[0], &q.Options[1], &q.Options[2], &q.Options[3],
		&q.AnswerIndex, &q.AnswerText, &q.AnswerAccept, &q.Explanation,
		&q.Figure, &optionFigures, &q.HideChoiceText, &q.Difficulty, &q.Status,
		&q.Source, &q.CreatedBy, &q.ImportedAt, &q.UpdatedAt)
	if err == nil && optionFigures != "" && optionFigures != "[]" {
		err = json.Unmarshal([]byte(optionFigures), &q.OptionFigures)
		if err == nil {
			empty := true
			for _, fig := range q.OptionFigures {
				if fig != "" {
					empty = false
					break
				}
			}
			if empty {
				q.OptionFigures = nil
			}
		}
	}
	q.Mode = models.QuestionMode(q.Options)
	return q, err
}

func (s *Store) ListQuestions(ctx context.Context, f models.QuestionFilter) (models.Page[models.Question], error) {
	where, args := questionWhere(f, false)
	var total int64
	if err := s.queryRow(ctx, "SELECT count(*) FROM questions q JOIN works w ON w.id=q.work_id "+where, args...).Scan(&total); err != nil {
		return models.Page[models.Question]{}, err
	}
	if f.Page < 1 {
		f.Page = 1
	}
	if f.PageSize < 1 || f.PageSize > 100 {
		f.PageSize = 20
	}
	args = append(args, f.PageSize, (f.Page-1)*f.PageSize)
	rows, err := s.query(ctx, "SELECT "+questionColumns+" FROM questions q JOIN works w ON w.id=q.work_id "+
		where+fmt.Sprintf(" ORDER BY q.work_id, q.seq NULLS LAST, q.id LIMIT $%d OFFSET $%d", len(args)-1, len(args)), args...)
	if err != nil {
		return models.Page[models.Question]{}, err
	}
	defer rows.Close()
	items := make([]models.Question, 0, f.PageSize)
	for rows.Next() {
		q, err := scanQuestion(rows)
		if err != nil {
			return models.Page[models.Question]{}, err
		}
		items = append(items, q)
	}
	return models.Page[models.Question]{Items: items, Total: total, Page: f.Page, PageSize: f.PageSize}, rows.Err()
}

// PickQuestions 随机抽取可作答的题目。选择/输入两种题型都支持。
func (s *Store) PickQuestions(ctx context.Context, f models.QuestionFilter) ([]models.Question, error) {
	return s.pickQuestions(ctx, s.DB.WithContext(ctx), f)
}

// PickQuestionsTx 在调用方事务内抽题，供面对面极限模式的 FOR UPDATE 流程使用。
func (s *Store) PickQuestionsTx(ctx context.Context, tx *gorm.DB, f models.QuestionFilter) ([]models.Question, error) {
	return s.pickQuestions(ctx, tx, f)
}

func (s *Store) pickQuestions(ctx context.Context, db *gorm.DB, f models.QuestionFilter) ([]models.Question, error) {
	where, args := questionWhere(f, true)
	limit := f.Limit
	if limit < 1 {
		limit = 10
	}
	if limit > 1000 {
		limit = 1000
	}
	args = append(args, limit)
	rows, err := db.Raw("SELECT "+questionColumns+" FROM questions q JOIN works w ON w.id=q.work_id "+
		where+fmt.Sprintf(" ORDER BY random() LIMIT $%d", len(args)), args...).Rows()
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]models.Question, 0, limit)
	for rows.Next() {
		q, err := scanQuestion(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, q)
	}
	return out, rows.Err()
}

func questionWhere(f models.QuestionFilter, answerable bool) (string, []any) {
	args := []any{}
	conds := []string{"1=1"}
	status := f.Status
	if status == "" {
		status = "published"
	}
	if status != "all" {
		args = append(args, status)
		conds = append(conds, fmt.Sprintf("COALESCE(q.status,'published')=$%d", len(args)))
	}
	if f.WorkID > 0 {
		args = append(args, f.WorkID)
		conds = append(conds, fmt.Sprintf("q.work_id=$%d", len(args)))
	}
	if subject := strings.TrimSpace(f.Subject); subject != "" {
		args = append(args, subject)
		conds = append(conds, fmt.Sprintf("COALESCE(w.subject,'chinese')=$%d", len(args)))
	}
	if f.MaxLevel > 0 {
		args = append(args, f.MaxLevel)
		conds = append(conds, fmt.Sprintf("COALESCE(w.level_rank,0) <= $%d", len(args)))
	}
	if len(f.WorkIDs) > 0 {
		args = append(args, f.WorkIDs)
		conds = append(conds, fmt.Sprintf("q.work_id = ANY($%d)", len(args)))
	}
	if len(f.ExcludeIDs) > 0 {
		args = append(args, f.ExcludeIDs)
		conds = append(conds, fmt.Sprintf("NOT (q.id = ANY($%d))", len(args)))
	}
	if search := strings.TrimSpace(f.Search); search != "" {
		args = append(args, "%"+search+"%")
		conds = append(conds, fmt.Sprintf("(q.question ILIKE $%d OR COALESCE(q.answer_text,'') ILIKE $%d OR COALESCE(w.title,'') ILIKE $%d)", len(args), len(args), len(args)))
	}
	if f.QType != "" {
		args = append(args, f.QType)
		conds = append(conds, fmt.Sprintf("q.qtype=$%d", len(args)))
	}
	if len(f.QTypes) > 0 {
		args = append(args, f.QTypes)
		conds = append(conds, fmt.Sprintf("q.qtype = ANY($%d)", len(args)))
	}
	if len(f.Difficult) > 0 {
		args = append(args, f.Difficult)
		conds = append(conds, fmt.Sprintf("COALESCE(q.difficulty,2) = ANY($%d)", len(args)))
	}
	if answerable {
		conds = append(conds, "COALESCE(w.status,'published')='published'")
		conds = append(conds, `(
			(COALESCE(q.option_a,'')<>'' AND COALESCE(q.option_b,'')<>'' AND COALESCE(q.option_c,'')<>'' AND COALESCE(q.option_d,'')<>'' AND q.answer_index BETWEEN 0 AND 3)
			OR
			((COALESCE(q.option_a,'')='' OR COALESCE(q.option_b,'')='' OR COALESCE(q.option_c,'')='' OR COALESCE(q.option_d,'')='') AND btrim(COALESCE(q.answer_text,''))<>'')
		)`)
	}
	return " WHERE " + strings.Join(conds, " AND "), args
}

func (s *Store) GetQuestion(ctx context.Context, id int64) (models.Question, error) {
	q, err := scanQuestion(s.queryRow(ctx, "SELECT "+questionColumns+" FROM questions q JOIN works w ON w.id=q.work_id WHERE q.id=$1", id))
	return q, mapErr(err)
}

func questionFingerprint(workID int64, question string) string {
	sum := sha1.Sum([]byte(strconv.FormatInt(workID, 10) + "|" + question))
	return hex.EncodeToString(sum[:])
}

func (s *Store) CreateQuestion(ctx context.Context, q models.Question, createdBy int64) (models.Question, error) {
	if q.Status == "" {
		q.Status = "published"
	}
	if q.Source == "" {
		q.Source = "custom"
	}
	if q.Difficulty < 1 || q.Difficulty > 3 {
		q.Difficulty = 2
	}
	out, err := scanQuestion(s.queryRow(ctx, `INSERT INTO questions
		(work_id, seq, qtype, question, option_a, option_b, option_c, option_d,
		 answer_index, answer_text, answer_accept, explanation, difficulty, status, source, created_by, fingerprint, updated_at)
		VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17,now())
		RETURNING id, work_id, (SELECT title FROM works WHERE id=$1), (SELECT COALESCE(book,'') FROM works WHERE id=$1),
		seq, COALESCE(qtype,''), question, COALESCE(option_a,''), COALESCE(option_b,''), COALESCE(option_c,''), COALESCE(option_d,''),
		answer_index, COALESCE(answer_text,''), COALESCE(answer_accept,''), COALESCE(explanation,''), '', '[]'::jsonb::text, FALSE, COALESCE(difficulty,2), COALESCE(status,'published'),
		COALESCE(source,'imported'), created_by, COALESCE(imported_at,now()), COALESCE(updated_at,now())`,
		q.WorkID, q.Seq, nullIfEmpty(q.QType), q.Question,
		q.Options[0], q.Options[1], q.Options[2], q.Options[3],
		q.AnswerIndex, q.AnswerText, q.AnswerAccept, q.Explanation, q.Difficulty, q.Status, q.Source, createdBy,
		questionFingerprint(q.WorkID, q.Question)))
	if IsUniqueViolation(err) {
		return models.Question{}, ErrConflict
	}
	if IsForeignKeyViolation(err) {
		return models.Question{}, ErrNotFound
	}
	if err != nil {
		return models.Question{}, err
	}
	_ = s.RefreshWorkCount(ctx, out.WorkID)
	return out, nil
}

func (s *Store) UpdateQuestion(ctx context.Context, id int64, q models.Question) (models.Question, error) {
	var oldWorkID int64
	if err := s.queryRow(ctx, "SELECT work_id FROM questions WHERE id=$1", id).Scan(&oldWorkID); err != nil {
		return models.Question{}, mapErr(err)
	}
	if q.Status == "" {
		q.Status = "published"
	}
	if q.Difficulty < 1 || q.Difficulty > 3 {
		q.Difficulty = 2
	}
	out, err := scanQuestion(s.queryRow(ctx, `UPDATE questions SET
		work_id=$2, seq=$3, qtype=$4, question=$5, option_a=$6, option_b=$7, option_c=$8, option_d=$9,
		answer_index=$10, answer_text=$11, answer_accept=$12, explanation=$13, difficulty=$14,
		status=$15, fingerprint=$16, updated_at=now()
		WHERE id=$1 RETURNING
		id, work_id, (SELECT title FROM works WHERE id=$2), (SELECT COALESCE(book,'') FROM works WHERE id=$2),
		seq, COALESCE(qtype,''), question, COALESCE(option_a,''), COALESCE(option_b,''), COALESCE(option_c,''), COALESCE(option_d,''),
		answer_index, COALESCE(answer_text,''), COALESCE(answer_accept,''), COALESCE(explanation,''), '', '[]'::jsonb::text, FALSE, COALESCE(difficulty,2), COALESCE(status,'published'),
		COALESCE(source,'imported'), created_by, COALESCE(imported_at,now()), COALESCE(updated_at,now())`,
		id, q.WorkID, q.Seq, nullIfEmpty(q.QType), q.Question,
		q.Options[0], q.Options[1], q.Options[2], q.Options[3],
		q.AnswerIndex, q.AnswerText, q.AnswerAccept, q.Explanation, q.Difficulty, q.Status,
		questionFingerprint(q.WorkID, q.Question)))
	if IsUniqueViolation(err) {
		return models.Question{}, ErrConflict
	}
	if IsForeignKeyViolation(err) {
		return models.Question{}, ErrNotFound
	}
	if err != nil {
		return models.Question{}, err
	}
	_ = s.RefreshWorkCount(ctx, oldWorkID)
	if out.WorkID != oldWorkID {
		_ = s.RefreshWorkCount(ctx, out.WorkID)
	}
	return out, nil
}

func (s *Store) DeleteQuestion(ctx context.Context, id int64) error {
	var workID int64
	if err := s.queryRow(ctx, "DELETE FROM questions WHERE id=$1 RETURNING work_id", id).Scan(&workID); err != nil {
		return mapErr(err)
	}
	_ = s.RefreshWorkCount(ctx, workID)
	return nil
}

func (s *Store) QuestionTypes(ctx context.Context, subject string) ([]string, error) {
	where := "WHERE COALESCE(q.qtype,'')<>'' AND COALESCE(w.status,'published')='published'"
	args := []any{}
	if subject = strings.TrimSpace(subject); subject != "" {
		args = append(args, subject)
		where += fmt.Sprintf(" AND COALESCE(w.subject,'chinese')=$%d", len(args))
	}
	rows, err := s.query(ctx, `SELECT q.qtype FROM questions q JOIN works w ON w.id=q.work_id `+where+`
		GROUP BY q.qtype ORDER BY count(*) DESC`, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []string{}
	for rows.Next() {
		var t string
		if err := rows.Scan(&t); err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

// QuestionsByIDs loads questions into a map, preserving no particular order.
func (s *Store) QuestionsByIDs(ctx context.Context, ids []int64) (map[int64]models.Question, error) {
	out := make(map[int64]models.Question, len(ids))
	if len(ids) == 0 {
		return out, nil
	}
	rows, err := s.query(ctx, "SELECT "+questionColumns+" FROM questions q JOIN works w ON w.id=q.work_id WHERE q.id = ANY($1)", ids)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		q, err := scanQuestion(rows)
		if err != nil {
			return nil, err
		}
		out[q.ID] = q
	}
	return out, rows.Err()
}
