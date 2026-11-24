# Job Posting Service database and running

## Requirements

Use JDK 21. On this machine, set `$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.10'` before invoking `mvnw.cmd`; the inherited JAVA_HOME currently points at JDK 17.

Provide `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `JWT_SECRET` through the environment. JWT_SECRET must match Auth Service. The default URL is `jdbc:postgresql://localhost:15432/searchjob_jobs?currentSchema=jobs`; HTTP port is 3004. Company Service defaults to `http://localhost:3003` and can be changed using `COMPANY_SERVICE_URL`.

## Migration

V5/V6 add structured job addresses, the local administrative catalog and a bundled Vietnam province/ward snapshot. See [structured-locations.md](structured-locations.md) for runtime grants, legacy-data backfill limitations and deployment order. These migrations do not map existing location strings automatically.

V7 removes district references and the `district_id` column/index. Existing wards under districts are reparented to the province before district catalog rows are removed. The API now uses only `provinceId`, `wardId` and `addressLine`; wards must belong directly to the selected province. Previously applied migration files remain unchanged.

The database and `jobs` schema must already exist. Flyway runs V1 for business tables, V2 for reference data and V3 for lifecycle audit fields and the local company visibility projection. JPA only validates the schema. Runtime account `svc_jobs` needs DML and sequence permissions. Set `MIGRATION_DB_USERNAME` and `MIGRATION_DB_PASSWORD` to a schema owner or dedicated migration account with CREATE on `jobs`. Ensure this migration account grants DML on its new tables and sequence usage to the runtime account, including default privileges for future migrations. Infrastructure's default privileges apply only to the role that created them. Do not edit already applied V1/V2 migrations.

Flyway uses baseline version 0 when an initialized `jobs` schema contains infrastructure's `outbox` but no schema history. It does not recreate or modify outbox. An empty `jobs` schema also migrates successfully. These migrations target a database without legacy business tables; an existing Hibernate-created business schema must be assessed and migrated explicitly before rollout. Do not mark legacy tables as migrated or drop them automatically.

V1 deliberately allows missing draft content, category and deadline. Publish/resume and ACTIVE edits now enforce required content in the service. Auth users and companies are logical UUID references without cross-database foreign keys. Soft delete requires is_deleted and deleted_at to agree. Saved jobs have a unique user/job pair. V4 removes the verification expiry column. company_visibility is a local, durable projection, not the Company Service source of truth.

## Start and test

Start with `.\mvnw.cmd spring-boot:run` after setting environment variables. `POST /api/v1/recruiter/jobs` requires a signed access token with RECRUITER role and job_post:create or job_post:* permission. Body `{}` creates an incomplete draft; company ownership comes from Company Service. VERIFIED company is required at publish/resume and ACTIVE edit time, not draft creation. API details and permission matrix are in `docs/api.md`.

Tests use the database selected by the same environment variables. Always select a dedicated disposable database: tests write and remove fixture records. The integration suite stubs Company Service over local HTTP; it does not prove real cross-service integration. Set `JOBS_SCHEDULING_ENABLED=false` for the test command, then run `.\mvnw.cmd -B test`. The new REST tests use an injected mutable clock and invoke maintenance explicitly. To package, run `.\mvnw.cmd -B -DskipTests package` after tests pass. The original outbox-preservation test assumes the test schema contains an infrastructure outbox table before its first migration; use the context test alone to verify a schema without outbox.

For this task, PostgreSQL 17 was initialized in `target/pg-test`, listening only on 127.0.0.1:25432. Databases jobs_test and jobs_clean are disposable. SQL and test logs are under target and must not be treated as production data. The server is stopped after verification.

## Maintenance settings

`JOBS_SCHEDULING_ENABLED` defaults to true. Expiration runs every `JOB_EXPIRATION_DELAY_MS` (default 30000) and updates up to 100 due rows using SKIP LOCKED and optimistic-version increments. Public and saved predicates check deadline directly and do not wait for the worker.

Company verification has no TTL. V4 drops valid_until; apply this migration with the service deployment. COMPANY_VISIBILITY_TTL is no longer used. `COMPANY_REFRESH_DELAY_MS` defaults to 30000; each run synchronizes up to 100 companies with active/paused jobs. A valid Company response of UNVERIFIED/PENDING/REJECTED hides jobs until verification succeeds again. Connection or response failures preserve the last known state. Company Service resets verification only when name or tax code changes. Other profile edits preserve VERIFIED. The scheduling pool has two threads so a slow synchronization does not occupy the expiration thread.

GET never refreshes company state or writes counters. /health has no dependency; /ready checks DB only. See `docs/design-decisions.md` for availability and consistency trade-offs.

## Scope

The REST contract now documents 19 operations: recruiter CRUD/lifecycle, public jobs/search, saved jobs, category/skill/location catalogs and health/readiness. A successful create returns HTTP 201 with `{code,message,data}` and a Location header whose recruiter GET route is implemented. Payment/quota is deferred by user request; gRPC, events and real FE/cross-service integration are not completed by this REST release.


## V9: admin job categories and optional company industry

V9 adds nullable industry_id, is_active default true, a normalized unique category-name index,
and jobs.deleted_industries for durable deletion tombstones. All existing positions stay enabled and unparented.
Resolve any existing names duplicated under lower(btrim(category_name)) before applying V9; migration fails rather
than merging referenced data. Grant runtime DML on deleted_industries as well as job_categories.

Both services use KAFKA_BROKERS (default localhost:9092) and COMPANY_KAFKA_TOPIC
(default searchjob.company.events). Job Service uses JOBS_INDUSTRY_CONSUMER_GROUP
(default job-posting-industry-events), auto-offset-reset earliest, record acknowledgments and unlimited retries.
Keep the consumer group stable. Deletion and assignment serialize using PostgreSQL transaction advisory locks;
failed transactions roll back both tombstones and detach updates. Cache eviction happens after commit.
JOBS_INDUSTRY_EVENTS_ENABLED defaults true; set false only in tests or when explicitly disabling synchronization.
Kafka and company-outbox messages must be retained until all consumers have processed them; rebuilding the jobs
DB requires replaying deletion events or reconciling parents with company before reopening writes.

Deploy V9 and the consumer before enabling the company industry-deletion publisher. Industry deletion detaches
positions eventually, while an unavailable company lookup returns 503 for operations needing parent data.
The Kafka consumer and publisher use Spring Boot's Kafka starter so template and listener auto-configuration
are available on Spring Boot 4.

Verification (24/11/2026): job-posting full suite: 57 tests, 0 failures/errors, 1 skipped
(optional compiled Application Service client); company industry CRUD/outbox targeted suite: 3 passed.
Job tests used isolated PostgreSQL 17, JDK 21, SPRING_CACHE_TYPE=none, JOBS_SCHEDULING_ENABLED=false
and JOBS_INDUSTRY_EVENTS_ENABLED=false. The disposable PostgreSQL server was stopped afterward.
HTTP company stubs and direct consumer calls verify behavior; a live Kafka broker round trip was not tested.
An unrelated existing company tax-lookup test expects data.active while the current DTO exposes isActive.
