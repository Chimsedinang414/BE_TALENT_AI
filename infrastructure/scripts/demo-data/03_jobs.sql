-- Six demo JDs for Northstar Digital Labs. Run in searchjob_jobs after latest job migrations V1-V8.
BEGIN;

INSERT INTO jobs.job_categories(category_name, description) VALUES
    ('Software Engineering', 'Software development and engineering'),
    ('Data and AI', 'Data engineering, analytics and artificial intelligence'),
    ('Product and Design', 'Product management and design')
ON CONFLICT (category_name) DO NOTHING;

INSERT INTO jobs.skills(skill_name) VALUES
    ('Java'), ('Spring Boot'), ('PostgreSQL'), ('Docker'), ('Kafka'),
    ('Python'), ('JavaScript'), ('React'), ('Figma'), ('SQL')
ON CONFLICT (skill_name) DO NOTHING;

CREATE TEMP TABLE seed_jobs (
    id UUID PRIMARY KEY, n INT, title TEXT, category TEXT, province TEXT,
    level TEXT, kind TEXT, mode TEXT, salary_min BIGINT, salary_max BIGINT,
    skills TEXT[], requirements TEXT, description TEXT
) ON COMMIT DROP;

INSERT INTO seed_jobs VALUES
('b3000000-0000-4000-8000-000000000001',1,'Java Backend Developer','Software Engineering','Thành phố Hà Nội','JUNIOR','FULL_TIME','HYBRID',18000000,28000000,ARRAY['Java','Spring Boot','PostgreSQL','Docker'],'Từ 2 năm kinh nghiệm Java; sử dụng Spring Boot, REST API và PostgreSQL; biết Docker; có tư duy kiểm thử và xử lý sự cố.','Phát triển API và dịch vụ backend cho nền tảng thương mại số; phối hợp cùng nhóm sản phẩm và QA; tham gia review code và cải thiện hiệu năng.'),
('b3000000-0000-4000-8000-000000000002',2,'Senior Java Platform Engineer','Software Engineering','Thành phố Hà Nội','SENIOR','FULL_TIME','HYBRID',40000000,60000000,ARRAY['Java','Spring Boot','Kafka','Docker','PostgreSQL'],'Từ 5 năm kinh nghiệm backend; thiết kế hệ thống phân tán; thành thạo Java, Spring Boot, Kafka và Docker; có kinh nghiệm dẫn dắt kỹ thuật.','Thiết kế và vận hành nền tảng dịch vụ quy mô lớn; xây dựng luồng sự kiện tin cậy; hướng dẫn kỹ sư trong nhóm và phối hợp với kiến trúc sư.'),
('b3000000-0000-4000-8000-000000000003',3,'React Frontend Developer','Software Engineering','Thành phố Hồ Chí Minh','MIDDLE','FULL_TIME','REMOTE',25000000,38000000,ARRAY['JavaScript','React'],'Từ 3 năm phát triển giao diện web; thành thạo JavaScript và React; hiểu responsive design, REST API và accessibility.','Xây dựng giao diện tuyển dụng và dashboard doanh nghiệp; tối ưu trải nghiệm trên thiết bị di động; phối hợp với designer và backend.'),
('b3000000-0000-4000-8000-000000000004',4,'Data Analyst','Data and AI','Thành phố Hồ Chí Minh','JUNIOR','FULL_TIME','HYBRID',18000000,28000000,ARRAY['SQL','Python','PostgreSQL'],'Từ 2 năm phân tích dữ liệu; viết SQL tốt; sử dụng Python để làm sạch và phân tích dữ liệu; trình bày kết quả rõ ràng.','Phân tích hành vi người dùng và hiệu quả sản phẩm; xây dựng báo cáo định kỳ; làm việc với Product để chuyển câu hỏi kinh doanh thành insight.'),
('b3000000-0000-4000-8000-000000000005',5,'Product Designer','Product and Design','Thành phố Đà Nẵng','MIDDLE','FULL_TIME','HYBRID',22000000,34000000,ARRAY['Figma'],'Từ 3 năm thiết kế sản phẩm số; thành thạo Figma và prototyping; có portfolio thể hiện nghiên cứu người dùng và thiết kế tương tác.','Dẫn dắt quy trình thiết kế từ discovery đến handoff; thực hiện usability test; duy trì design system cùng nhóm sản phẩm.'),
('b3000000-0000-4000-8000-000000000006',6,'Python Data Engineer','Data and AI','Thành phố Hà Nội','MIDDLE','FULL_TIME','ONSITE',30000000,45000000,ARRAY['Python','PostgreSQL','Docker'],'Từ 3 năm xây dựng data pipeline; thành thạo Python và PostgreSQL; biết Docker, kiểm soát chất lượng dữ liệu và tối ưu truy vấn.','Xây dựng pipeline phục vụ phân tích và cá nhân hóa; tích hợp dữ liệu từ nhiều dịch vụ; đảm bảo chất lượng và khả năng quan sát của pipeline.');

INSERT INTO jobs.job_posts (
    job_post_id, company_id, created_by, category_id, title, description, requirements,
    benefits, salary_min, salary_max, salary_currency, is_salary_negotiable, location,
    experience_level, job_type, work_mode, head_count, deadline, post_status,
    published_at, created_at, updated_at
)
SELECT j.id, 'b1000000-0000-4000-8000-000000000001'::uuid,
       'a1000000-0000-4000-8000-000000000001'::uuid, c.category_id,
       j.title, j.description, j.requirements,
       'Thưởng tháng 13; bảo hiểm sức khỏe; ngân sách học tập; 12 ngày phép năm; thiết bị làm việc.',
       j.salary_min, j.salary_max, 'VND', FALSE, j.province,
       j.level, j.kind, j.mode, 2, now() + interval '60 days', 'ACTIVE',
       now() - j.n * interval '1 day', now() - j.n * interval '1 day', now()
FROM seed_jobs j
JOIN jobs.job_categories c ON c.category_name = j.category
ON CONFLICT (job_post_id) DO UPDATE SET
    title = excluded.title, description = excluded.description,
    requirements = excluded.requirements, benefits = excluded.benefits,
    salary_min = excluded.salary_min, salary_max = excluded.salary_max,
    location = excluded.location, experience_level = excluded.experience_level,
    job_type = excluded.job_type, work_mode = excluded.work_mode,
    deadline = excluded.deadline, post_status = excluded.post_status,
    updated_at = now();

INSERT INTO jobs.job_requirement_skills(job_post_id, skill_id)
SELECT j.id, s.skill_id FROM seed_jobs j
CROSS JOIN LATERAL unnest(j.skills) AS req(skill_name)
JOIN jobs.skills s ON s.skill_name = req.skill_name
ON CONFLICT DO NOTHING;

-- Structured province locations required by current job APIs (seed V6).
INSERT INTO jobs.job_post_locations(job_post_id, position, province_id)
SELECT j.id, 0, l.id
FROM seed_jobs j JOIN jobs.locations l ON l.type = 'PROVINCE' AND l.name = j.province
ON CONFLICT (job_post_id, position) DO UPDATE SET province_id = excluded.province_id;

INSERT INTO jobs.company_visibility(company_id, eligible, checked_at)
VALUES ('b1000000-0000-4000-8000-000000000001'::uuid, TRUE, now())
ON CONFLICT (company_id) DO UPDATE SET eligible = TRUE, checked_at = excluded.checked_at;

COMMIT;
