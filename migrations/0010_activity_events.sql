-- 玩家行为事件，供后台精细统计与 Prometheus 指标使用。
CREATE TABLE IF NOT EXISTS activity_events (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT REFERENCES users(id) ON DELETE CASCADE,
    event_type  TEXT NOT NULL,
    mode        TEXT NOT NULL DEFAULT '',
    subject     TEXT NOT NULL DEFAULT '',
    question_id BIGINT,
    correct     BOOLEAN,
    points      INTEGER NOT NULL DEFAULT 0,
    detail      JSONB NOT NULL DEFAULT '{}'::jsonb,
    ip          TEXT NOT NULL DEFAULT '',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_activity_user_time ON activity_events(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_activity_type_time ON activity_events(event_type, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_activity_time ON activity_events(created_at DESC);
