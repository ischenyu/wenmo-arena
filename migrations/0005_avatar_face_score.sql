-- 头像上传目录由应用管理；面对面每题开始时间用于与房间一致的速度计分。
ALTER TABLE face_matches ADD COLUMN IF NOT EXISTS host_question_started_at TIMESTAMPTZ;
ALTER TABLE face_matches ADD COLUMN IF NOT EXISTS guest_question_started_at TIMESTAMPTZ;
