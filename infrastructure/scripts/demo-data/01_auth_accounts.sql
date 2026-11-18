-- Demo accounts. Run in the Auth Neon database after Auth migrations.
-- All demo passwords are DemoPass123! (BCrypt cost 12; development only).
BEGIN;
INSERT INTO auth.roles(name, description) VALUES
 ('RECRUITER','Recruiter and employer managing job postings and candidates'),
 ('CANDIDATE','Job seeker candidate applying for jobs')
ON CONFLICT(name) DO NOTHING;

WITH seed(id,email,display_name,role_name) AS (VALUES
 ('a1000000-0000-4000-8000-000000000001'::uuid,'recruiter@northstar-demo.vn','Nguyễn Minh Anh','RECRUITER'),
 ('a2000000-0000-4000-8000-000000000001'::uuid,'linh.nguyen@example.test','Nguyễn Khánh Linh','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000002'::uuid,'quang.tran@example.test','Trần Minh Quang','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000003'::uuid,'mai.pham@example.test','Phạm Ngọc Mai','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000004'::uuid,'duc.le@example.test','Lê Hoàng Đức','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000005'::uuid,'thao.vo@example.test','Võ Thanh Thảo','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000006'::uuid,'nam.do@example.test','Đỗ Hải Nam','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000007'::uuid,'vy.hoang@example.test','Hoàng Bảo Vy','CANDIDATE'),
 ('a2000000-0000-4000-8000-000000000008'::uuid,'tuan.bui@example.test','Bùi Anh Tuấn','CANDIDATE')
), inserted AS (
 INSERT INTO auth.users(id,email,password_hash,display_name,status,is_email_verified,created_at,updated_at)
 SELECT id,email,'$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G',display_name,'ACTIVE',TRUE,now(),now() FROM seed
 ON CONFLICT(email) DO UPDATE SET password_hash=excluded.password_hash,display_name=excluded.display_name,status='ACTIVE',is_email_verified=TRUE,updated_at=now()
 RETURNING id,email
)
INSERT INTO auth.user_roles(user_id,role_id)
SELECT i.id,r.id FROM inserted i JOIN seed s ON s.email=i.email JOIN auth.roles r ON r.name=s.role_name
ON CONFLICT(user_id,role_id) DO NOTHING;
COMMIT;
