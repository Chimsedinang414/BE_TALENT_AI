-- Six demo JDs for Northstar Digital Labs. Run in the Jobs Neon database after migrations V1-V8.
BEGIN;
INSERT INTO jobs.job_categories(category_name,description) VALUES
 ('Software Engineering','Software development and engineering'),('Data and AI','Data engineering and analytics'),('Product and Design','Product management and design')
ON CONFLICT(category_name) DO NOTHING;
INSERT INTO jobs.skills(skill_name) VALUES
 ('Java'),('Spring Boot'),('PostgreSQL'),('Docker'),('Kafka'),('Python'),('JavaScript'),('React'),('Figma'),('SQL')
ON CONFLICT(skill_name) DO NOTHING;

CREATE TEMP TABLE seed_jobs(id UUID PRIMARY KEY,n INT,title TEXT,category TEXT,province TEXT,level TEXT,kind TEXT,mode TEXT,
 salary_min BIGINT,salary_max BIGINT,skills TEXT[],requirements TEXT,description TEXT) ON COMMIT DROP;
INSERT INTO seed_jobs VALUES
 ('b3000000-0000-4000-8000-000000000001',1,'Java Backend Developer','Software Engineering','Thành phố Hà Nội','JUNIOR','FULL_TIME','HYBRID',18000000,28000000,ARRAY['Java','Spring Boot','PostgreSQL','Docker'],'Từ 2 năm Java; Spring Boot, REST API, PostgreSQL và Docker.','Phát triển API backend cho nền tảng thương mại số; phối hợp cùng QA và Product.'),
 ('b3000000-0000-4000-8000-000000000002',2,'Senior Java Platform Engineer','Software Engineering','Thành phố Hà Nội','SENIOR','FULL_TIME','HYBRID',40000000,60000000,ARRAY['Java','Spring Boot','Kafka','Docker','PostgreSQL'],'Từ 5 năm backend; hệ thống phân tán, Java, Kafka và kinh nghiệm dẫn dắt kỹ thuật.','Thiết kế nền tảng dịch vụ quy mô lớn và luồng xử lý sự kiện.'),
 ('b3000000-0000-4000-8000-000000000003',3,'React Frontend Developer','Software Engineering','Thành phố Hồ Chí Minh','MIDDLE','FULL_TIME','REMOTE',25000000,38000000,ARRAY['JavaScript','React'],'Từ 3 năm web; React, JavaScript, responsive design và REST API.','Xây dựng giao diện tuyển dụng, dashboard và tối ưu trải nghiệm mobile.'),
 ('b3000000-0000-4000-8000-000000000004',4,'Data Analyst','Data and AI','Thành phố Hồ Chí Minh','JUNIOR','FULL_TIME','HYBRID',18000000,28000000,ARRAY['SQL','Python','PostgreSQL'],'Từ 2 năm phân tích dữ liệu; SQL tốt, Python và khả năng trình bày insight.','Phân tích hành vi người dùng, xây dựng báo cáo và làm việc cùng Product.'),
 ('b3000000-0000-4000-8000-000000000005',5,'Product Designer','Product and Design','Thành phố Đà Nẵng','MIDDLE','FULL_TIME','HYBRID',22000000,34000000,ARRAY['Figma'],'Từ 3 năm thiết kế sản phẩm; Figma, prototyping và portfolio nghiên cứu người dùng.','Thiết kế trải nghiệm từ discovery đến handoff, duy trì design system.'),
 ('b3000000-0000-4000-8000-000000000006',6,'Python Data Engineer','Data and AI','Thành phố Hà Nội','MIDDLE','FULL_TIME','ONSITE',30000000,45000000,ARRAY['Python','PostgreSQL','Docker'],'Từ 3 năm data pipeline; Python, PostgreSQL, Docker và tối ưu truy vấn.','Xây dựng pipeline dữ liệu và đảm bảo chất lượng, khả năng quan sát.');

INSERT INTO jobs.job_posts(job_post_id,company_id,created_by,category_id,title,description,requirements,benefits,
 salary_min,salary_max,salary_currency,is_salary_negotiable,location,experience_level,job_type,work_mode,head_count,
 deadline,post_status,published_at,created_at,updated_at)
SELECT j.id,'b1000000-0000-4000-8000-000000000001'::uuid,'a1000000-0000-4000-8000-000000000001'::uuid,
 c.category_id,j.title,j.description,j.requirements,'Thưởng tháng 13; bảo hiểm sức khỏe; ngân sách học tập; 12 ngày phép năm.',
 j.salary_min,j.salary_max,'VND',FALSE,j.province,j.level,j.kind,j.mode,2,now()+interval '60 days','ACTIVE',
 now()-j.n*interval '1 day',now()-j.n*interval '1 day',now()
FROM seed_jobs j JOIN jobs.job_categories c ON c.category_name=j.category
ON CONFLICT(job_post_id) DO UPDATE SET title=excluded.title,description=excluded.description,requirements=excluded.requirements,
 benefits=excluded.benefits,salary_min=excluded.salary_min,salary_max=excluded.salary_max,location=excluded.location,
 experience_level=excluded.experience_level,job_type=excluded.job_type,work_mode=excluded.work_mode,
 deadline=excluded.deadline,post_status=excluded.post_status,updated_at=now();

INSERT INTO jobs.job_requirement_skills(job_post_id,skill_id)
SELECT j.id,s.skill_id FROM seed_jobs j CROSS JOIN LATERAL unnest(j.skills) AS req(skill_name)
JOIN jobs.skills s ON s.skill_name=req.skill_name ON CONFLICT DO NOTHING;
INSERT INTO jobs.job_post_locations(job_post_id,position,province_id)
SELECT j.id,0,l.id FROM seed_jobs j JOIN jobs.locations l ON l.type='PROVINCE' AND l.name=j.province
ON CONFLICT(job_post_id,position) DO UPDATE SET province_id=excluded.province_id;
INSERT INTO jobs.company_visibility(company_id,eligible,checked_at)
VALUES('b1000000-0000-4000-8000-000000000001'::uuid,TRUE,now())
ON CONFLICT(company_id) DO UPDATE SET eligible=TRUE,checked_at=excluded.checked_at;
COMMIT;
