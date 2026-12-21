-- 防刷分：每局玩家统计、低作答门槛与随机作答标记。
-- 只新增列/表，不删改既有字段。

ALTER TABLE match_players
    ADD COLUMN IF NOT EXISTS wrong_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS avg_elapsed_ms INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS fast_wrong_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS eligible BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE practice_sessions
    ADD COLUMN IF NOT EXISTS question_started_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS wrong_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS avg_elapsed_ms INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS fast_wrong_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS eligible BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE IF NOT EXISTS user_risk_flags (
    user_id                 BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    suspect_random_guesser  BOOLEAN NOT NULL DEFAULT FALSE,
    marked_at               TIMESTAMPTZ,
    games                   INTEGER NOT NULL DEFAULT 0,
    correct_count           BIGINT NOT NULL DEFAULT 0,
    wrong_count             BIGINT NOT NULL DEFAULT 0,
    accuracy                INTEGER NOT NULL DEFAULT 0,
    avg_elapsed_ms          INTEGER NOT NULL DEFAULT 0,
    fast_wrong_count        BIGINT NOT NULL DEFAULT 0,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_user_risk_suspect ON user_risk_flags(suspect_random_guesser, marked_at DESC);

-- 历史对局尽量补齐可推导的统计；无法推导的 elapsed 保留 0。
UPDATE match_players mp
SET wrong_count = GREATEST(m.question_count - mp.correct_count, 0)
FROM matches m
WHERE m.id = mp.match_id
  AND mp.wrong_count = 0;

UPDATE match_players mp
SET avg_elapsed_ms = COALESCE((
    SELECT ROUND(AVG(ma.elapsed_ms))::int
    FROM match_answers ma
    WHERE ma.match_id = mp.match_id AND ma.user_id = mp.user_id
), 0)
WHERE mp.avg_elapsed_ms = 0;

UPDATE match_players mp
SET fast_wrong_count = COALESCE((
    SELECT count(*)::int
    FROM match_answers ma
    WHERE ma.match_id = mp.match_id
      AND ma.user_id = mp.user_id
      AND ma.is_correct = FALSE
      AND ma.elapsed_ms <= 6666
), 0)
WHERE mp.fast_wrong_count = 0;

UPDATE practice_sessions
SET question_started_at = COALESCE(question_started_at, started_at),
    wrong_count = GREATEST(COALESCE(array_length(question_ids, 1), 0) - correct_count, 0)
WHERE question_started_at IS NULL OR wrong_count = 0;
