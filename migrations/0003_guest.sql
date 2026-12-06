-- 访客模式：临时账号不计入排行榜，24 小时后自动清理。
ALTER TABLE users ADD COLUMN IF NOT EXISTS is_guest BOOLEAN NOT NULL DEFAULT false;
CREATE INDEX IF NOT EXISTS idx_users_guest ON users(is_guest, created_at);
