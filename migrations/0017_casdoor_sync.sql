-- 过渡期 Casdoor 账号/密码同步队列。
-- 注册或改密时写入待同步记录，后台任务重试直到 Casdoor 成功创建/更新用户。
CREATE TABLE IF NOT EXISTS casdoor_sync_jobs (
    user_id         BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    attempts        INTEGER NOT NULL DEFAULT 0,
    last_error      TEXT NOT NULL DEFAULT '',
    last_attempt_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_casdoor_sync_due
    ON casdoor_sync_jobs (last_attempt_at, updated_at);
