-- 语文大比拼初始迁移。
-- 兼容由 extract_pg.py 导入的既有题库：works/questions 使用 CREATE TABLE IF NOT EXISTS，
-- 业务新增列全部使用 ADD COLUMN IF NOT EXISTS，不破坏指纹唯一约束和导入脚本。

CREATE TABLE IF NOT EXISTS users (
    id            BIGSERIAL PRIMARY KEY,
    username      TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    nickname      TEXT NOT NULL,
    role          TEXT NOT NULL DEFAULT 'player',
    status        TEXT NOT NULL DEFAULT 'active',
    avatar        TEXT NOT NULL DEFAULT '',
    total_score   BIGINT NOT NULL DEFAULT 0,
    games_played  INTEGER NOT NULL DEFAULT 0,
    wins          INTEGER NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_login_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS works (
    id             BIGSERIAL PRIMARY KEY,
    title          TEXT NOT NULL,
    book           TEXT,
    unit           TEXT,
    description    TEXT,
    source_file    TEXT,
    question_count INTEGER DEFAULT 0,
    fingerprint    TEXT UNIQUE,
    imported_at    TIMESTAMPTZ DEFAULT now()
);

CREATE TABLE IF NOT EXISTS questions (
    id             BIGSERIAL PRIMARY KEY,
    work_id        BIGINT NOT NULL REFERENCES works(id) ON DELETE CASCADE,
    seq            INTEGER,
    qtype          TEXT,
    question       TEXT NOT NULL,
    option_a       TEXT,
    option_b       TEXT,
    option_c       TEXT,
    option_d       TEXT,
    answer_index   INTEGER,
    answer_text    TEXT,
    explanation    TEXT,
    raw_json       TEXT,
    fingerprint    TEXT UNIQUE,
    imported_at    TIMESTAMPTZ DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_q_work ON questions(work_id);
CREATE INDEX IF NOT EXISTS idx_q_type ON questions(qtype);
CREATE INDEX IF NOT EXISTS idx_q_work_seq ON questions(work_id, seq);

ALTER TABLE works
    ADD COLUMN IF NOT EXISTS difficulty INTEGER NOT NULL DEFAULT 2,
    ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'published',
    ADD COLUMN IF NOT EXISTS source TEXT NOT NULL DEFAULT 'imported',
    ADD COLUMN IF NOT EXISTS created_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();

ALTER TABLE questions
    ADD COLUMN IF NOT EXISTS difficulty INTEGER NOT NULL DEFAULT 2,
    ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'published',
    ADD COLUMN IF NOT EXISTS source TEXT NOT NULL DEFAULT 'imported',
    ADD COLUMN IF NOT EXISTS created_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS answer_accept TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE INDEX IF NOT EXISTS idx_w_book ON works(book);
CREATE INDEX IF NOT EXISTS idx_w_unit ON works(unit);
CREATE INDEX IF NOT EXISTS idx_w_status ON works(status);
CREATE INDEX IF NOT EXISTS idx_q_status ON questions(status);
CREATE INDEX IF NOT EXISTS idx_q_difficulty ON questions(difficulty);
CREATE INDEX IF NOT EXISTS idx_users_score ON users(total_score DESC);

CREATE TABLE IF NOT EXISTS matches (
    id                   TEXT PRIMARY KEY,
    room_code            TEXT NOT NULL,
    host_user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question_count       INTEGER NOT NULL,
    seconds_per_question INTEGER NOT NULL,
    config               JSONB NOT NULL DEFAULT '{}'::jsonb,
    started_at           TIMESTAMPTZ NOT NULL,
    ended_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS match_players (
    match_id      TEXT NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    user_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    score         INTEGER NOT NULL DEFAULT 0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    rank          INTEGER NOT NULL,
    PRIMARY KEY (match_id, user_id)
);

CREATE TABLE IF NOT EXISTS match_answers (
    match_id     TEXT NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question_id  BIGINT NOT NULL,
    answer       TEXT NOT NULL DEFAULT '',
    is_correct   BOOLEAN NOT NULL DEFAULT FALSE,
    elapsed_ms   INTEGER NOT NULL DEFAULT 0,
    points       INTEGER NOT NULL DEFAULT 0,
    answered_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (match_id, user_id, question_id)
);

CREATE INDEX IF NOT EXISTS idx_matches_started ON matches(started_at DESC);
CREATE INDEX IF NOT EXISTS idx_match_players_user ON match_players(user_id);
