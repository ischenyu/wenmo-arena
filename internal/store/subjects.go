package store

import (
	"context"

	"wenmo-arena/internal/models"
)

// ListSubjects returns active subjects and their ordered level definitions.
func (s *Store) ListSubjects(ctx context.Context) ([]models.Subject, error) {
	rows, err := s.Pool.Query(ctx, `SELECT code, name, description, icon FROM subjects
		WHERE active ORDER BY sort_order, code`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []models.Subject{}
	index := map[string]int{}
	for rows.Next() {
		var item models.Subject
		if err := rows.Scan(&item.Code, &item.Name, &item.Description, &item.Icon); err != nil {
			return nil, err
		}
		item.Levels = []models.SubjectLevel{}
		index[item.Code] = len(out)
		out = append(out, item)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	levelRows, err := s.Pool.Query(ctx, `SELECT subject_code, rank, name, description
		FROM subject_levels ORDER BY subject_code, rank`)
	if err != nil {
		return nil, err
	}
	defer levelRows.Close()
	for levelRows.Next() {
		var code string
		var level models.SubjectLevel
		if err := levelRows.Scan(&code, &level.Rank, &level.Name, &level.Description); err != nil {
			return nil, err
		}
		if i, ok := index[code]; ok {
			out[i].Levels = append(out[i].Levels, level)
		}
	}
	return out, levelRows.Err()
}
