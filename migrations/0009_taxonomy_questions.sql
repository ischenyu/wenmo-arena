-- 扩展题库来源与图形题支持，并加入数学/物理/化学/生物学科。
-- 外部题库使用 external_id 做幂等导入，不依赖标题或题干的唯一指纹。

ALTER TABLE works ADD COLUMN IF NOT EXISTS external_id TEXT;
ALTER TABLE questions ADD COLUMN IF NOT EXISTS external_id TEXT;
ALTER TABLE questions ADD COLUMN IF NOT EXISTS figure TEXT NOT NULL DEFAULT '';
ALTER TABLE questions ADD COLUMN IF NOT EXISTS option_figures JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE questions ADD COLUMN IF NOT EXISTS hide_choice_text BOOLEAN NOT NULL DEFAULT FALSE;

CREATE UNIQUE INDEX IF NOT EXISTS idx_works_external_id
    ON works(external_id) WHERE external_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_questions_external_id
    ON questions(external_id) WHERE external_id IS NOT NULL;

INSERT INTO subjects(code, name, description, icon, sort_order) VALUES
    ('math', '数学', '数与代数、图形几何、统计概率', '数', 30),
    ('physics', '物理', '力学、电学、光学与热学', '物', 40),
    ('chemistry', '化学', '物质构成、化学反应与实验', '化', 50),
    ('biology', '生物', '细胞、遗传、生态与人体', '生', 60)
ON CONFLICT (code) DO NOTHING;

INSERT INTO subject_levels(subject_code, rank, name, description) VALUES
    ('chinese', 1, '初中', '初中语文，包含小学基础'),
    ('chinese', 2, '高中', '高中语文，包含初中'),
    ('math', 1, '初中', '初中数学，包含小学基础'),
    ('math', 2, '高中', '高中数学，包含初中'),
    ('physics', 1, '初中', '初中物理'),
    ('physics', 2, '高中', '高中物理，包含初中'),
    ('chemistry', 1, '初中', '初中化学'),
    ('chemistry', 2, '高中', '高中化学，包含初中'),
    ('biology', 1, '初中', '初中生物'),
    ('biology', 2, '高中', '高中生物，包含初中')
ON CONFLICT (subject_code, rank) DO NOTHING;
