-- LOCAL TEST DATA ONLY. Run with psql -v ON_ERROR_STOP=1 -f this-file.
-- Dedicated qa-search accounts; existing user/company/job data is never overwritten.
\set ON_ERROR_STOP on
\encoding UTF8
\connect searchjob_auth
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
INSERT INTO auth.users(id,email,password_hash,display_name,status,is_email_verified,created_at,updated_at)
SELECT ('fa200000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,
 CASE WHEN n<=3 THEN 'qa-search-recruiter'||n ELSE 'qa-search-candidate'||(n-3) END||'@example.com',
 crypt('QaSearch2026!',gen_salt('bf',10)),
 CASE WHEN n<=3 THEN 'QA Search Recruiter '||n ELSE 'QA Search Candidate '||(n-3) END,
 'ACTIVE',true,now(),now() FROM generate_series(1,6) n
ON CONFLICT(id) DO NOTHING;
INSERT INTO auth.user_roles(user_id,role_id)
SELECT u.id,r.id FROM auth.users u JOIN auth.roles r ON r.name=CASE WHEN u.email LIKE 'qa-search-recruiter%' THEN 'RECRUITER' ELSE 'CANDIDATE' END
WHERE u.id::text LIKE 'fa200000-0000-4000-8000-%' ON CONFLICT DO NOTHING;
COMMIT;
\connect searchjob_company
BEGIN;
INSERT INTO company.companies(id,user_id,company_name,description,tax_code,verification_status,company_size,contact_email,address)
SELECT ('fa100000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,
 ('fa200000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,
 CASE n WHEN 1 THEN 'QA Search Technology' WHEN 2 THEN 'QA Search Đa Ngành (không logo)' ELSE 'QA Search Chưa Đăng Tin' END,
 'Công ty giả lập phục vụ kiểm thử tìm việc, tin tuyển dụng và ứng tuyển. Không phải tin tuyển dụng thực tế.',
 'QA-SEARCH-2026-'||n,'VERIFIED',100,'qa-search-recruiter'||n||'@example.com','Đà Nẵng, Việt Nam'
FROM generate_series(1,3) n ON CONFLICT(id) DO NOTHING;
COMMIT;
\connect searchjob_jobs
BEGIN;
INSERT INTO jobs.job_categories(category_name,description) VALUES
 ('Kế toán','QA: kế toán và tài chính'),('Marketing','QA: marketing và truyền thông'),
 ('Kinh doanh','QA: kinh doanh và phát triển thị trường'),('Nhân sự','QA: nhân sự'),('Logistics','QA: vận hành và logistics')
ON CONFLICT(category_name) DO NOTHING;
INSERT INTO jobs.skills(skill_name) VALUES ('Selenium'),('Manual Testing'),('Automation Testing'),('Excel'),('SQL'),('Business Analysis'),('SEO'),('Communication')
ON CONFLICT(skill_name) DO NOTHING;
INSERT INTO jobs.company_visibility(company_id,eligible,checked_at)
SELECT ('fa100000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,true,now() FROM generate_series(1,3) n
ON CONFLICT(company_id) DO UPDATE SET eligible=true,checked_at=excluded.checked_at;
CREATE TEMP TABLE qa_cases(n integer PRIMARY KEY,title text,category text,province bigint,low bigint,high bigint) ON COMMIT DROP;
INSERT INTO qa_cases VALUES
 (1,'Automation Tester','Software Engineering',1000048,10000000,20000000),
 (2,'Quality Assurance Engineer','Software Engineering',1000001,15000000,25000000),
 (3,'Business Analyst','Software Engineering',1000048,15000000,25000000),
 (4,'Manual Tester QA','Software Engineering',1000048,10000000,15000000),
 (5,'Java Developer','Software Engineering',1000001,15000000,25000000),
 (6,'React Developer','Software Engineering',1000079,15000000,25000000),
 (7,'Python Developer','Software Engineering',1000048,15000000,25000000),
 (8,'Backend Developer','Software Engineering',1000001,15000000,25000000),
 (9,'Frontend Developer','Software Engineering',1000048,NULL,NULL),
 (10,'Security Tester - HTML Safety Fixture','Software Engineering',1000001,20000000,30000000),
 (11,'Developer - Tuyển gấp còn 2 ngày','Software Engineering',1000048,25000000,25000000),
 (12,'Developer - Tiêu đề dài','Software Engineering',1000079,25000000,35000000),
 (13,'Tester QA - Tạm dừng','Software Engineering',1000048,10000000,20000000),
 (14,'Developer - Đã đóng','Software Engineering',1000001,15000000,25000000),
 (15,'Tester - Hết hạn','Software Engineering',1000048,10000000,20000000),
 (16,'Automation Tester - Bản nháp đủ thông tin','Software Engineering',1000048,10000000,20000000),
 (17,'Tester - Bản nháp thiếu mô tả','Software Engineering',1000001,10000000,20000000),
 (18,'Developer - Đã xóa mềm','Software Engineering',1000079,15000000,25000000),
 (19,'Node.js Developer','Software Engineering',1000001,9000000,10000000),
 (20,'PHP Developer','Software Engineering',1000048,10000000,10000000),
 (21,'Mobile Developer','Software Engineering',1000079,10000000,15000000),
 (22,'Android Developer','Software Engineering',1000031,15000000,15000000),
 (23,'iOS Developer','Software Engineering',1000046,15000000,20000000),
 (24,'Full Stack Developer','Software Engineering',1000092,20000000,20000000),
 (25,'Game Developer','Software Engineering',1000048,20000000,25000000),
 (26,'DevOps Engineer','Software Engineering',1000001,25000000,25000000),
 (27,'Cloud Engineer','Software Engineering',1000079,25000000,30000000),
 (28,'Embedded Developer','Software Engineering',1000048,30000000,40000000),
 (29,'Database Developer','Software Engineering',1000001,40000000,50000000),
 (30,'Software Architect','Software Engineering',1000079,50000000,70000000),
 (31,'Technical Support Engineer','Software Engineering',1000092,NULL,NULL),
 (32,'Nhân viên kế toán tổng hợp','Kế toán',1000048,10000000,20000000),
 (33,'Kế toán thuế','Kế toán',1000001,15000000,25000000),
 (34,'Kế toán công nợ','Kế toán',1000079,8000000,12000000),
 (35,'Kế toán trưởng','Kế toán',1000048,25000000,35000000),
 (36,'Kế toán nội bộ bán thời gian','Kế toán',1000031,5000000,9000000),
 (37,'Thực tập sinh kế toán','Kế toán',1000046,3000000,5000000),
 (38,'Marketing Executive','Marketing',1000048,10000000,15000000),
 (39,'Digital Marketing Specialist','Marketing',1000001,15000000,25000000),
 (40,'Content Marketing','Marketing',1000079,NULL,NULL),
 (41,'Business Developer - Phát triển thị trường','Kinh doanh',1000048,10000000,20000000),
 (42,'Sales Developer - Khách hàng doanh nghiệp','Kinh doanh',1000001,15000000,25000000),
 (43,'Chuyên viên tuyển dụng','Nhân sự',1000079,12000000,18000000),
 (44,'Điều phối Logistics','Logistics',1000031,10000000,15000000),
 (45,'Data Analyst','Data and AI',1000048,15000000,25000000),
 (46,'UI UX Designer','Product and Design',1000092,18000000,28000000);
INSERT INTO jobs.job_posts(job_post_id,company_id,created_by,category_id,title,description,requirements,benefits,
 salary_min,salary_max,salary_currency,is_salary_negotiable,location,experience_level,job_type,work_mode,head_count,
 deadline,post_status,published_at,created_at,is_deleted,deleted_at,closed_at,application_count)
SELECT ('fa300000-0000-4000-8000-'||lpad(q.n::text,12,'0'))::uuid,
 ('fa100000-0000-4000-8000-'||lpad((CASE WHEN n<=18 THEN 1 ELSE 2 END)::text,12,'0'))::uuid,
 ('fa200000-0000-4000-8000-'||lpad((CASE WHEN n<=18 THEN 1 ELSE 2 END)::text,12,'0'))::uuid,c.category_id,
 CASE WHEN n=12 THEN rpad('[QA] Developer - Tiêu đề dài ',200,'kiểm thử giao diện ') ELSE '[QA] '||q.title END,
 CASE WHEN n=17 THEN NULL ELSE '<p><strong>Mô tả công việc</strong></p><ul><li>Tham gia dự án kiểm thử tìm việc tại '||l.name||'.</li><li>Phối hợp với nhóm, báo cáo tiến độ và đảm bảo chất lượng sản phẩm.</li></ul>'||
 CASE WHEN n=2 THEN '<p>Sử dụng Selenium để viết và bảo trì kịch bản kiểm thử tự động.</p>' ELSE '' END||
 CASE WHEN n=10 THEN '<script>window.__qaSearchXssExecuted=true</script><img src="invalid-qa-image" onerror="window.__qaSearchXssExecuted=true"><p>Kiểm thử an toàn HTML: script và onerror không được thực thi.</p>' ELSE '' END END,
 CASE WHEN n=2 THEN 'Kỹ năng Selenium, SQL, Automation Testing.' WHEN n=1 THEN 'Kinh nghiệm 1–2 năm; cấp bậc Nhân viên (JUNIOR). Automation Testing, Java, SQL.'
 WHEN q.category='Kế toán' THEN 'Nghiệp vụ kế toán, Excel, kiểm tra chứng từ và lập báo cáo.' ELSE 'Giao tiếp tốt, kỹ năng chuyên môn phù hợp; chủ động và làm việc nhóm.' END,
 '<ul><li>Bảo hiểm theo quy định.</li><li>Đào tạo và đánh giá định kỳ.</li><li>Thiết bị làm việc và nghỉ phép.</li></ul>',
 q.low,q.high,'VND',q.low IS NULL,l.name,
 CASE WHEN n IN (1,16) THEN 'JUNIOR' WHEN n=37 THEN 'INTERN' ELSE (ARRAY['INTERN','FRESHER','JUNIOR','MIDDLE','SENIOR','EXPERT'])[1+(n%6)] END,
 CASE WHEN n IN (1,16) THEN 'FULL_TIME' WHEN n=37 THEN 'INTERNSHIP' WHEN n=36 THEN 'PART_TIME' ELSE (ARRAY['FULL_TIME','PART_TIME','CONTRACT','INTERNSHIP','FREELANCE'])[1+(n%5)] END,
 CASE WHEN n=1 THEN 'ONSITE' ELSE (ARRAY['ONSITE','HYBRID','REMOTE'])[1+(n%3)] END,2,
 CASE WHEN n=15 THEN now()-interval '1 day' WHEN n=11 THEN now()+interval '2 days' ELSE now()+interval '90 days' END,
 CASE n WHEN 13 THEN 'PAUSED' WHEN 14 THEN 'CLOSED' WHEN 15 THEN 'EXPIRED' WHEN 16 THEN 'DRAFT' WHEN 17 THEN 'DRAFT' ELSE 'ACTIVE' END,
 CASE WHEN n IN(16,17) THEN NULL WHEN n BETWEEN 5 AND 8 THEN date_trunc('hour',now())-interval '2 hours' ELSE now()-n*interval '20 minutes' END,
 CASE WHEN n BETWEEN 5 AND 8 THEN date_trunc('hour',now())-interval '2 hours' ELSE now()-n*interval '20 minutes' END,
 n=18,CASE WHEN n=18 THEN now() END,CASE WHEN n=14 THEN now() END,CASE WHEN n=1 THEN 3 ELSE 0 END
FROM qa_cases q JOIN jobs.job_categories c ON c.category_name=q.category JOIN jobs.locations l ON l.id=q.province
ON CONFLICT(job_post_id) DO NOTHING;
INSERT INTO jobs.job_post_locations(job_post_id,position,province_id,address_line)
SELECT ('fa300000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,0,province,'Văn phòng QA Search - dữ liệu kiểm thử' FROM qa_cases
ON CONFLICT DO NOTHING;
INSERT INTO jobs.job_requirement_skills(job_post_id,skill_id)
SELECT j.job_post_id,s.skill_id FROM jobs.job_posts j JOIN jobs.skills s ON s.skill_name=CASE
 WHEN j.job_post_id::text IN ('fa300000-0000-4000-8000-000000000001','fa300000-0000-4000-8000-000000000002') THEN 'Selenium'
 WHEN j.category_id=(SELECT category_id FROM jobs.job_categories WHERE category_name='Kế toán') THEN 'Excel' ELSE 'Communication' END
WHERE j.job_post_id::text LIKE 'fa300000-0000-4000-8000-%' ON CONFLICT DO NOTHING;
DO $$ BEGIN
 IF (SELECT count(*) FROM jobs.job_posts WHERE job_post_id::text LIKE 'fa300000-0000-4000-8000-%' AND post_status='ACTIVE' AND NOT is_deleted AND deadline>now())<>40 THEN RAISE EXCEPTION 'Expected 40 active QA posts'; END IF;
 IF (SELECT count(*) FROM jobs.job_posts WHERE company_id='fa100000-0000-4000-8000-000000000001' AND NOT is_deleted)<>17 THEN RAISE EXCEPTION 'Expected 17 non-deleted recruiter posts'; END IF;
END $$;
COMMIT;
\connect searchjob_applications
BEGIN;
-- Snapshot-only application fixtures: these do not provision downloadable CV files.
INSERT INTO application.applications(id,job_id,company_id,applicant_id,resume_id,resume_object_key,resume_file_name,
 resume_content_type,resume_size_bytes,resume_version,job_snapshot,applicant_snapshot,cover_letter,status,created_at,updated_at)
SELECT ('fa400000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,'fa300000-0000-4000-8000-000000000001','fa100000-0000-4000-8000-000000000001',
 ('fa200000-0000-4000-8000-'||lpad((n+3)::text,12,'0'))::uuid,('fa500000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,
 'qa-search-fixtures/not-uploaded/candidate-'||n||'.pdf','QA-Candidate-'||n||'.pdf','application/pdf',1024,1,
 jsonb_build_object('jobId','fa300000-0000-4000-8000-000000000001','title','[QA] Automation Tester','companyId','fa100000-0000-4000-8000-000000000001','companyName','QA Search Technology','location','Thành phố Đà Nẵng','employmentType','FULL_TIME','experienceLevel','JUNIOR','requiredSkills',jsonb_build_array('Selenium'),'snapshotAt',now()),
 jsonb_build_object('userId','fa200000-0000-4000-8000-'||lpad((n+3)::text,12,'0'),'fullName','QA Search Candidate '||n,'email','qa-search-candidate'||n||'@example.com','phone','090000000'||n,'headline','QA Tester','skills',jsonb_build_array('Selenium','SQL'),'yearsOfExperience',2,'snapshotAt',now()),
 'Hồ sơ giả lập kiểm thử danh sách, trạng thái và xóa mềm. Không có file CV đính kèm thực tế.',
 (ARRAY['submitted','reviewing','shortlisted'])[n],now(),now()
FROM generate_series(1,3) n ON CONFLICT(id) DO NOTHING;
INSERT INTO application.status_history(id,application_id,new_status,changed_by,note,created_at,application_version)
SELECT ('fa600000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,('fa400000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,
 (ARRAY['submitted','reviewing','shortlisted'])[n],('fa200000-0000-4000-8000-'||lpad((n+3)::text,12,'0'))::uuid,'QA initial state fixture',now(),0
FROM generate_series(1,3) n ON CONFLICT DO NOTHING;
COMMIT;
