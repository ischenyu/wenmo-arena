-- 客户端错误日志：Android 等客户端崩溃或异常时上报，管理后台查看。
CREATE TABLE IF NOT EXISTS client_error_logs (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT REFERENCES users(id) ON DELETE SET NULL,
    device_id     TEXT NOT NULL DEFAULT '',
    platform      TEXT NOT NULL DEFAULT 'android',
    app_version   TEXT NOT NULL DEFAULT '',
    os_version    TEXT NOT NULL DEFAULT '',
    device_model  TEXT NOT NULL DEFAULT '',
    level         TEXT NOT NULL DEFAULT 'error',
    kind          TEXT NOT NULL DEFAULT 'exception',
    message       TEXT NOT NULL DEFAULT '',
    stack_trace   TEXT NOT NULL DEFAULT '',
    context       JSONB NOT NULL DEFAULT '{}'::jsonb,
    ip            TEXT NOT NULL DEFAULT '',
    ip_location   TEXT NOT NULL DEFAULT '',
    occurred_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_client_error_logs_created
    ON client_error_logs (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_client_error_logs_occurred
    ON client_error_logs (occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_client_error_logs_user
    ON client_error_logs (user_id);
CREATE INDEX IF NOT EXISTS idx_client_error_logs_level
    ON client_error_logs (level);
CREATE INDEX IF NOT EXISTS idx_client_error_logs_platform
    ON client_error_logs (platform);
