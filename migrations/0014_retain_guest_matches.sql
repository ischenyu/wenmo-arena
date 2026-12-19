-- 访客账号清理后仍保留全局对局记录；玩家明细由 match_players 的级联负责。
ALTER TABLE matches DROP CONSTRAINT IF EXISTS matches_host_user_id_fkey;
ALTER TABLE matches ALTER COLUMN host_user_id DROP NOT NULL;
ALTER TABLE matches
    ADD CONSTRAINT matches_host_user_id_fkey
    FOREIGN KEY (host_user_id) REFERENCES users(id) ON DELETE SET NULL;
