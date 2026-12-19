-- 个人主页背景图；仅保存本地上传路径。
ALTER TABLE users ADD COLUMN IF NOT EXISTS background TEXT NOT NULL DEFAULT '';
