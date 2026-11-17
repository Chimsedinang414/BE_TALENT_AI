-- Demo logins for the recruitment seed. Run in searchjob_auth after auth schema migrations.
-- Password for every account: DemoPass123! (BCrypt cost 12; never use for real accounts).
BEGIN;

INSERT INTO auth.roles (name, description)
VALUES ('RECRUITER', 'Recruiter and employer managing job postings and candidates'),
       ('CANDIDATE', 'Job seeker candidate applying for jobs')
ON CONFLICT (name) DO NOTHING;

WITH seed_users(id, email, password_hash, display_name) AS (
    VALUES
      ('a1000000-0000-4000-8000-000000000001'::uuid, 'recruiter@northstar-demo.vn', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Nguyễn Minh Anh'),
      ('a2000000-0000-4000-8000-000000000001'::uuid, 'linh.nguyen@example.test', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Nguyễn Khánh Linh'),
      ('a2000000-0000-4000-8000-000000000002'::uuid, 'quang.tran@example.test', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Trần Minh Quang'),
      ('a2000000-0000-4000-8000-000000000003'::uuid, 'leducman6b@gmail.com', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Phạm Ngọc Mai'),
      ('a2000000-0000-4000-8000-000000000004'::uuid, 'nguyenthinguyet15082004@gmail.com', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Lê Hoàng Đức'),
      ('a2000000-0000-4000-8000-000000000005'::uuid, 'dinhluu1259@gmail.com', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Võ Thanh Thảo'),
      ('a2000000-0000-4000-8000-000000000006'::uuid, 'nam.do@example.test', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Đỗ Hải Nam'),
      ('a2000000-0000-4000-8000-000000000007'::uuid, 'vy.hoang@example.test', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Hoàng Bảo Vy'),
      ('a2000000-0000-4000-8000-000000000008'::uuid, 'tuan.bui@example.test', '$2b$12$m4sdv.9qDiis5fAZj4ausO2JcFNEp.B8b/Hd/532ppTdpeDcF5m/G', 'Bùi Anh Tuấn')
), upserted AS (
    INSERT INTO auth.users (id, email, password_hash, display_name, status, is_email_verified, created_at, updated_at)
    SELECT id, email, password_hash, display_name, 'ACTIVE', TRUE, now(), now() FROM seed_users
    ON CONFLICT (email) DO UPDATE SET
      password_hash = excluded.password_hash,
      display_name = excluded.display_name,
      status = 'ACTIVE',
      is_email_verified = TRUE,
      updated_at = now()
    RETURNING id, email
)
INSERT INTO auth.user_roles (user_id, role_id)
SELECT u.id, r.id
FROM upserted u
JOIN auth.roles r ON r.name = CASE WHEN u.email = 'recruiter@northstar-demo.vn' THEN 'RECRUITER' ELSE 'CANDIDATE' END
ON CONFLICT (user_id, role_id) DO NOTHING;

COMMIT;
