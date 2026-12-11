-- Preserve existing skills, including names that differ only by case or whitespace.
INSERT INTO jobs.skills (skill_name) VALUES
    ('Kế toán tổng hợp'),
    ('Microsoft Excel'),
    ('MISA'),
    ('FAST Accounting'),
    ('Kế toán thuế'),
    ('Báo cáo tài chính'),
    ('Quản lý công nợ'),
    ('Phân tích số liệu'),
    ('Quản lý chứng từ'),
    ('Làm việc nhóm')
ON CONFLICT (lower(btrim(skill_name))) DO NOTHING;
