-- 地理学科与初中/高中级别。
INSERT INTO subjects(code, name, description, icon, sort_order) VALUES
    ('geography', '地理', '自然地理、人文地理与区域认知', '地', 70)
ON CONFLICT (code) DO NOTHING;

INSERT INTO subject_levels(subject_code, rank, name, description) VALUES
    ('geography', 1, '初中', '初中地理'),
    ('geography', 2, '高中', '高中地理，包含初中')
ON CONFLICT (subject_code, rank) DO NOTHING;
