-- 极限模式：固定总时长、无固定题量，服务端按剩余时间结算。
ALTER TABLE practice_sessions
    ADD COLUMN IF NOT EXISTS mode TEXT NOT NULL DEFAULT 'standard',
    ADD COLUMN IF NOT EXISTS duration_seconds INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS ends_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS config JSONB NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE face_matches
    ADD COLUMN IF NOT EXISTS mode TEXT NOT NULL DEFAULT 'standard',
    ADD COLUMN IF NOT EXISTS duration_seconds INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS ends_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS config JSONB NOT NULL DEFAULT '{}'::jsonb;

CREATE INDEX IF NOT EXISTS idx_practice_ends ON practice_sessions(ends_at) WHERE ends_at IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_face_ends ON face_matches(ends_at) WHERE ends_at IS NOT NULL;
