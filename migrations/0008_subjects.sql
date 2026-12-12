-- 多学科与分级：科目表、科目等级表，以及作品上的科目/等级归属。
CREATE TABLE IF NOT EXISTS subjects (
    code        TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    icon        TEXT NOT NULL DEFAULT '',
    sort_order  INTEGER NOT NULL DEFAULT 0,
    active      BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS subject_levels (
    subject_code TEXT NOT NULL REFERENCES subjects(code) ON DELETE CASCADE,
    rank         INTEGER NOT NULL,
    name         TEXT NOT NULL,
    description  TEXT NOT NULL DEFAULT '',
    PRIMARY KEY (subject_code, rank)
);

INSERT INTO subjects(code, name, description, icon, sort_order) VALUES
    ('chinese', '语文', '古诗文、阅读与语文知识', '语', 10),
    ('english', '英语', '分级词汇，选择正确的词义', 'En', 20)
ON CONFLICT (code) DO NOTHING;

INSERT INTO subject_levels(subject_code, rank, name, description) VALUES
    ('english', 1, '初中', '初中核心词汇，适合入门'),
    ('english', 2, '高中', '高中词汇，包含初中'),
    ('english', 3, '四级', '大学英语四级，包含高中及以下'),
    ('english', 4, '六级', '大学英语六级，包含四级及以下'),
    ('english', 5, '考研', '考研英语，包含六级及以下'),
    ('english', 6, '托福', '托福词汇，包含考研及以下'),
    ('english', 7, 'SAT', 'SAT 词汇，包含全部级别')
ON CONFLICT (subject_code, rank) DO NOTHING;

ALTER TABLE works ADD COLUMN IF NOT EXISTS subject TEXT NOT NULL DEFAULT 'chinese';
ALTER TABLE works ADD COLUMN IF NOT EXISTS level_rank INTEGER NOT NULL DEFAULT 0;
ALTER TABLE works ADD COLUMN IF NOT EXISTS level_name TEXT NOT NULL DEFAULT '';

CREATE INDEX IF NOT EXISTS idx_works_subject_level ON works(subject, level_rank);
