# Recruitment demo seed

Seed data for one verified demo company, six job posts, and eight candidate accounts/profiles. It uses stable UUIDs and can be rerun safely. The SQL files target separate service databases; do not run the files against a single database unless the schemas have all been installed there.

## Run order

1. Apply the latest Auth Service migrations, then run `01_auth_accounts.sql` in `searchjob_auth`.
2. Apply the Company Service schema, then run `02_company.sql` in `searchjob_company`.
3. Apply Job Posting Service migrations V1–V8, including reference data and Vietnam locations, then run `03_jobs.sql` in `searchjob_jobs`.
4. Apply profile migration V003, then run `04_candidate_profiles.js` with `mongosh` connected to MongoDB. Example: `mongosh "$MONGODB_URI" 04_candidate_profiles.js`.

Run each SQL file with `psql -d <service_database> -v ON_ERROR_STOP=1 -f <file>`. The company and jobs databases use their service schemas as defined by the migrations.

## Demo credentials

All accounts use the password `DemoPass123!`. Usernames are email addresses.

| Role | Username |
| --- | --- |
| RECRUITER | `recruiter@northstar-demo.vn` |
| CANDIDATE | `linh.nguyen@example.test` |
| CANDIDATE | `quang.tran@example.test` |
| CANDIDATE | `mai.pham@example.test` |
| CANDIDATE | `duc.le@example.test` |
| CANDIDATE | `thao.vo@example.test` |
| CANDIDATE | `nam.do@example.test` |
| CANDIDATE | `vy.hoang@example.test` |
| CANDIDATE | `tuan.bui@example.test` |

These are fictitious development credentials. The password is BCrypt-hashed with cost 12 in Auth DB. Candidate profiles share UUIDs with their Auth users; each profile's desired title, skills, location, and experience align with at least one seeded JD. No real CV files or job applications are created.

## Seeded company and jobs

Company: Northstar Digital Labs (`b1000000-0000-4000-8000-000000000001`), owned by the recruiter account. It has all fields from `company.companies` populated where applicable and is marked VERIFIED so its ACTIVE job posts are eligible for public search.

Job posts: Java Backend Developer, Senior Java Platform Engineer, React Frontend Developer, Data Analyst, Product Designer, and Python Data Engineer. Candidate profiles are matched across these job families.
