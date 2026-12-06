-- 单人练习与面对面 PK 的无状态 HTTP 会话存储。
-- 这两类模式不依赖 WebSocket，可在 Vercel Serverless 环境使用。

CREATE TABLE IF NOT EXISTS practice_sessions (
    id            UUID PRIMARY KEY,
    user_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question_ids  BIGINT[] NOT NULL,
    answers       JSONB NOT NULL DEFAULT '{}'::jsonb,
    score         INTEGER NOT NULL DEFAULT 0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    started_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at   TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_practice_user ON practice_sessions(user_id, started_at DESC);

CREATE TABLE IF NOT EXISTS face_matches (
    id             UUID PRIMARY KEY,
    host_user_id   BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    guest_user_id  BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    guest_token    TEXT NOT NULL UNIQUE,
    question_ids   BIGINT[] NOT NULL,
    assignments    JSONB NOT NULL DEFAULT '[]'::jsonb,
    answers        JSONB NOT NULL DEFAULT '[]'::jsonb,
    host_score     INTEGER NOT NULL DEFAULT 0,
    guest_score    INTEGER NOT NULL DEFAULT 0,
    host_correct   INTEGER NOT NULL DEFAULT 0,
    guest_correct  INTEGER NOT NULL DEFAULT 0,
    current_index  INTEGER NOT NULL DEFAULT 0,
    status         TEXT NOT NULL DEFAULT 'playing',
    started_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at    TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_face_host ON face_matches(host_user_id, started_at DESC);
CREATE INDEX IF NOT EXISTS idx_face_guest ON face_matches(guest_user_id, started_at DESC);
