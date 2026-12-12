-- IP 属地：只保存最近一次请求的原始 IP，展示时由服务端查询离线库。
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_ip TEXT NOT NULL DEFAULT '';

-- 头像只能来自本地上传目录；清理历史上通过“头像 URL”功能写入的外部链接。
UPDATE users SET avatar=''
WHERE avatar <> '' AND avatar NOT LIKE '/uploads/avatars/%';
