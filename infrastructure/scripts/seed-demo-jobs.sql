-- Local & Cloud search demo seed script. Stable IDs make repeat runs safe.
BEGIN;

-- 1. Đảm bảo công ty demo được verified nếu schema company tồn tại
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema='company' AND table_name='companies') THEN
    UPDATE company.companies SET verification_status='VERIFIED', updated_at=now(), version=version+1
    WHERE id='04a2e966-5fe9-49bd-8acd-7df65d9b8028' AND verification_status <> 'VERIFIED';
  END IF;
END $$;

-- 2. Đảm bảo visibility của công ty demo là eligible để tin hiển thị public
INSERT INTO jobs.company_visibility(company_id, eligible, checked_at)
VALUES ('04a2e966-5fe9-49bd-8acd-7df65d9b8028', true, now())
ON CONFLICT(company_id) DO UPDATE SET eligible=true, checked_at=excluded.checked_at;

-- 3. Tạo 10 công việc demo có đầy đủ kỹ năng, mức lương, địa điểm
CREATE TEMP TABLE demo_jobs (n INT, title TEXT, category TEXT, location TEXT, level TEXT, kind TEXT, mode TEXT, low BIGINT, high BIGINT, negotiable BOOLEAN, skills TEXT[]) ON COMMIT DROP;
INSERT INTO demo_jobs VALUES
(1,'[DEMO] Java Backend Developer','Software Engineering','Hà Nội','JUNIOR','FULL_TIME','ONSITE',15000000,25000000,false,ARRAY['Java','Spring Boot','PostgreSQL']),
(2,'[DEMO] Senior Java Engineer','Software Engineering','Thành phố Hồ Chí Minh','SENIOR','FULL_TIME','HYBRID',35000000,55000000,false,ARRAY['Java','Spring Boot','Kafka','Docker']),
(3,'[DEMO] React Frontend Developer','Software Engineering','Đà Nẵng','MIDDLE','FULL_TIME','REMOTE',22000000,35000000,false,ARRAY['React','JavaScript']),
(4,'[DEMO] Python AI Engineer','Data and AI','Hà Nội','MIDDLE','FULL_TIME','HYBRID',30000000,45000000,false,ARRAY['Python','Docker']),
(5,'[DEMO] Data Analyst Fresher','Data and AI','Thành phố Hồ Chí Minh','FRESHER','FULL_TIME','ONSITE',10000000,16000000,false,ARRAY['Python','PostgreSQL']),
(6,'[DEMO] UI UX Designer','Product and Design','Đà Nẵng','JUNIOR','CONTRACT','HYBRID',12000000,20000000,false,ARRAY['React']),
(7,'[DEMO] Backend Developer Intern','Software Engineering','Hà Nội','INTERN','INTERNSHIP','ONSITE',3000000,6000000,false,ARRAY['Java']),
(8,'[DEMO] Freelance Web Developer','Software Engineering','Cần Thơ','MIDDLE','FREELANCE','REMOTE',NULL,NULL,true,ARRAY['JavaScript','React']),
(9,'[DEMO] Product Designer Part Time','Product and Design','Huế','JUNIOR','PART_TIME','REMOTE',8000000,14000000,false,ARRAY['JavaScript']),
(10,'[DEMO] Expert Data Engineer','Data and AI','Hải Phòng','EXPERT','FULL_TIME','HYBRID',50000000,80000000,false,ARRAY['Python','PostgreSQL','Kafka','Docker']);

INSERT INTO jobs.job_posts(job_post_id, company_id, created_by, category_id, title, description, requirements, benefits,
salary_min,salary_max,salary_currency,is_salary_negotiable,location,experience_level,job_type,work_mode,head_count,deadline,post_status,published_at,created_at)
SELECT ('de000000-0000-4000-8000-' || lpad(d.n::text,12,'0'))::uuid,
'04a2e966-5fe9-49bd-8acd-7df65d9b8028'::uuid,'079f5547-12de-47e4-bb05-2f900456c4af'::uuid,c.category_id,d.title,
'Tin tuyển dụng demo để kiểm thử tìm kiếm: ' || d.title || '. Phát triển sản phẩm số và phối hợp cùng nhóm kỹ thuật tại ' || d.location || '.',
'Kỹ năng: ' || array_to_string(d.skills, ', ') || '. Chủ động học hỏi, giao tiếp và làm việc nhóm.',
'Lịch làm việc linh hoạt, đào tạo chuyên môn, môi trường hỗ trợ phát triển nghề nghiệp.',
d.low,d.high,'VND',d.negotiable,d.location,d.level,d.kind,d.mode,2,now()+interval '60 days','ACTIVE',now()-d.n*interval '1 hour',now()-d.n*interval '1 hour'
FROM demo_jobs d JOIN jobs.job_categories c ON c.category_name=d.category
ON CONFLICT(job_post_id) DO NOTHING;

INSERT INTO jobs.job_requirement_skills(job_post_id,skill_id)
SELECT ('de000000-0000-4000-8000-' || lpad(d.n::text,12,'0'))::uuid,s.skill_id
FROM demo_jobs d JOIN jobs.skills s ON s.skill_name=ANY(d.skills)
ON CONFLICT DO NOTHING;

COMMIT;