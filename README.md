# TALENT_AI

> **Bàn giao Admin cho máy mới:** xem [ADMIN-TEAM-SETUP.md](ADMIN-TEAM-SETUP.md) và bộ `docker-compose.admin-team.yml`. Không dùng `.env`/image/database private của máy cũ. Bộ này đang chờ tích hợp source upstream địa điểm `0aae146` trước khi nghiệm thu đầy đủ.

> Local update 2026-12-01: main/2de0d1b source has been merged for review without creating a commit. The running Admin test stack is isolated under `tmp/admin-runtime-20261201`; do not start the old stack on port8000 at the same time. See the latest entry in REPOSITORY-HANDOFF.md.

Trước khi chia sẻ thay đổi lên Git, đọc [bàn giao repository và phân loại file](REPOSITORY-HANDOFF.md).
Máy mới dùng một template `.env.example` cho cả full stack và Admin; không chép đè `.env` đang hoạt động. Chạy `scripts/start-admin.ps1` cho stack Admin.

## Local admin integration (Next.js frontend + backend)

Use the standalone `docker-compose.admin.yml` for admin work. It runs Redis,
Kafka, Auth, Company, Job Posting, Payment and the API Gateway, using the existing
database URLs and credentials from the repository-root `.env`. It does not need
AI server credentials, MongoDB or matching gRPC. Only the gateway is published,
bound to localhost. Database migrations and the normal company/payment outbox
workers still run, so use development databases.

Set `GATEWAY_PORT=8000` in backend `.env`; keep Next.js on port 3100. Start Docker
Desktop, then run from this repository:

```powershell
powershell -NoProfile -File scripts/start-admin.ps1
```

The current local `.env` selects `COMPOSE_FILE=docker-compose.admin.yml` and
`FRONTEND_URL=http://localhost:3100`, so ordinary `docker compose config`, `up`,
`ps` and `logs` use the admin stack. The startup script waits for healthchecks.
The full application Compose file still requires its own matching database
password and external AI token; selecting admin mode does not remove those
requirements or start Profile, Application, AI, Notification or Subscription.

Java 21 and Maven must be installed. The script packages JARs with the local Maven
cache, then builds runtime-only images, one service at a time for Docker Desktop
with limited memory. Auth
and the gateway are started first, then the remaining admin services. To restart
previously built images, add `-SkipBuild`.

The script generates `.env.admin.local` (Git-ignored) with a unique development
admin email and a random password. Only this Compose file enables Auth's
`local-admin` profile. After the normal roles are initialized, that profile creates
the new development account if absent; it never resets passwords or promotes an
existing account. Open `.env.admin.local` locally to sign in. Keep the file private
and keep using the same file on subsequent starts. The team's existing admin
account is left unchanged.

Editing `.env.admin.local` does not change credentials stored in the database.
Change the existing account first, then keep this file in sync before recreating
Auth. Startup accepts the short alias `admin.local@talentai.test` only when that
account already exists; automatic creation still requires a generated email and
strong password. Startup never renames accounts or resets their passwords.

Configure the existing frontend checkout once (replace its path if needed):

```powershell
powershell -NoProfile -File scripts/configure-admin-frontend.ps1 -FrontendPath 'C:\path\to\talentai-web'
```

This creates or updates the **frontend** `.env.local` without replacing other
settings. It selects the real company, job and admin job-category adapters and
sets `BACKEND_API_URL=http://localhost:8000/api/v1`. Other business areas stay
mocked until they have real adapters. Frontend auth always uses the real gateway.
Restart the frontend after configuring it:

```powershell
npm.cmd run dev -- --port 3100
```

- Admin login: `http://localhost:3100/admin/login`
- Gateway health: `http://localhost:8000/health`
- Swagger: `http://localhost:8000/docs/`
- Status: `docker compose -f docker-compose.admin.yml ps`
- Logs: `docker compose -f docker-compose.admin.yml logs --tail 80`
- Stop services while preserving data: `docker compose -f docker-compose.admin.yml stop`

After both applications are ready, check real login and the supported admin APIs:

```powershell
python scripts/check-admin-integration.py --frontend http://localhost:3100
```

Optionally add `--write-test` to create, read, update and delete one uniquely named
test position through the frontend BFF. The script does not print credentials,
cookies or tokens and deletes only its own test position. Successful read checks
do not prove that other, untested admin screens are integrated.

Do not merge the admin Compose file with the full application/infra Compose
files; doing so restores the unrelated mandatory AI settings. The full stack
still requires its own AI and internal-service credentials.

Supported real admin areas include company verification/documents, violation
reports, users/locks/history, job moderation/history, company suspension/restoration,
overview/audit data, catalog positions/industries/skills, and payment order lists/details, statistics,
transactions, cancellation and refund adapters. Financial refund writes require a
verified sandbox and paid test fixture; manual completion requires transfer evidence. Frontend `ADMIN_DATA_MODE=real` closes unsupported
admin APIs instead of falling through to mock while `DATA_MODE=mock` remains the
global default. `COMPANY_DATA_MODE=real` and `ADMIN_CATALOG_DATA_MODE=real` select
the existing feature adapters. `/api/bff/admin/integration` provides authenticated
capabilities: UI labels mock data and explains unavailable monitoring and detailed
statistics. The new main source provides Admin user management and job moderation;
the corresponding frontend BFF adapters have been tested on the isolated runtime. Location catalog management is unavailable.
Industry and skill APIs do not support status toggles or aliases; the BFF refuses
these edits and the UI limits the form to fields actually persisted. Do not use
mock login accounts against the real Auth database.

The expanded real integration check continues other flows after a failure and
reports PASS/BLOCKED/FAIL without credentials or tokens:

```powershell
python scripts/check-admin-flows.py --frontend http://localhost:3100
python scripts/check-admin-flows.py --frontend http://localhost:3100 --write-test
```

Write checks provision isolated candidate/recruiter fixtures, exercise catalog
CRUD and reload after writes, investigate/resolve/dismiss synthetic reports,
upload/read/approve/reject a synthetic image, and reject a test company. They
also create one **unpaid** VietQR order for detail checks and cancel it through
the recruiter API; no payment link is opened or payment/webhook submitted.
Company approval remains blocked without genuine tax-registration data and legal
documents. Test accounts, company, reports and cancelled order are retained because
there is no supported deletion API; reruns reuse `.env.admin-test.local` (ignored).
Catalog checks delete only their own newly created rows. Document checks delete
the synthetic document metadata through the existing recruiter API; that API does
not remove the underlying Cloudinary asset. Reports go to `tmp/admin-flow-results.json`;
`--followup` reruns repaired industries/company rejection and the order fixture,
writing `tmp/admin-followup-results.json`.

The frontend has a separate browser check against the already running local stack:

```powershell
# Run in talentai-web. Only a file path is passed; never put a password in a command.
$env:TALENTAI_ADMIN_ENV_FILE='E:\PBL_Backend\BE_TALENT_AI\.env.admin.local'
npm.cmd run test:admin-real
```

It uses a separate browser context, exercises actual login/screens and position
CRUD with reloads, and checks 1280px/375px layouts. Traces, videos and automatic
failure screenshots are disabled to keep login credentials out of artifacts.

Integration uncovered backend errors fixed in company-service: failed Cloudinary
uploads now return 503 without saving fake URLs; multipart limits match the
document service's 10 MB limit (12 MB request envelope); outbox inserts include the
required `aggregate_type`; industry listing batches company counts instead of
one query per industry. These fixes are retained in the new persistence/storage adapters.
The configured development database also had a lagging
industry identity counter (45 while existing IDs reached 62). It was advanced to
62 without changing existing rows. The diagnostic utility below is read-only by
default; `--apply` locks the industry table and **only advances** a lagging sequence:

```powershell
java --class-path C:\path\to\postgresql.jar scripts/RepairIndustrySequence.java
```

Backend now provides dedicated ADMIN user-management and job-moderation controllers.
Use `/api/v1/admin/users` and `/api/v1/admin/jobs` through the frontend BFF. Public
`GET /api/v1/jobs` cannot replace the Admin job list.
Gateway routes needed by supported flows are already present; this integration
does not invent missing backend contracts. Auth/Company Swagger documents are
reachable through gateway; Jobs/Payment Swagger may return 503 even while their
REST APIs work, so adapter payloads are also checked against source DTOs.

The optional read-only `scripts/CheckAdminDatabase.java` checks the four configured
PostgreSQL connections and existing active admin accounts using a PostgreSQL JDBC
driver on the classpath. It never changes accounts or prints passwords/tokens.
Application-service now uses PostgreSQL → Debezium → Kafka → Elasticsearch for CQRS.
See [the CQRS startup and verification guide](services/application-service/CQRS.md) for infrastructure, configuration, API examples and isolated integration tests.

## Local database setup

Each developer runs isolated database containers and volumes locally. Database schema changes are committed with their owning service so the team synchronizes by pulling code and applying migrations, not by sharing database dumps.

1. Copy `.env.example` to `.env` in the repository root, then fill every blank credential with a unique random local value. Compose intentionally refuses to start while required secrets are blank. `.env` is ignored by Git; never commit it or use local credentials in shared environments.
2. Start the infrastructure: `docker compose -f docker-compose.infra.yml up -d`.
3. Start auth-service; Flyway applies its versioned PostgreSQL migrations automatically. MongoDB creates the profile and notification databases, users, collections, validators, and indexes when its volume is first initialized.
4. For PostgreSQL changes, add the next `V<number>__description.sql` under `services/<service>/src/main/resources/db/migration/`; Flyway applies it when that service starts. For MongoDB changes, add the next zero-padded versioned script (for example `V002__add_profile_index.js`) under `infrastructure/scripts/db-init/`. Follow the ledger guard in `V001__initial_mongodb_schema.js` so each migration runs once, and apply pending scripts with:

   ```sh
   docker compose -f docker-compose.infra.yml exec -T mongodb sh -c 'for file in /migrations/*.js; do mongosh --quiet --username "$MONGO_INITDB_ROOT_USERNAME" --password "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin --file "$file" || exit 1; done'
   ```

   MongoDB initialization scripts run automatically for new volumes; the command above applies unapplied, ledger-tracked scripts to an existing local volume.

## Demo company and logo seeding

Company records must belong to a recruiter account. Do not insert demo companies directly into `company.companies` and then post jobs, because the job service also requires the company to be verified.

Use the repository seed runner after the API gateway and services are running:

```sh
python scripts/seed_demo_companies.py \
  --base-url http://localhost:8000 \
  --password 'DemoPass123' \
  --admin-email admin@example.com \
  --admin-password 'AdminPass123'
```

The runner:

1. registers or logs in one demo `RECRUITER` per company;
2. creates/updates the company through `PUT /api/v1/recruiter/company`;
3. uploads each WebP logo to Cloudinary;
4. uses the existing admin verification API to set `VERIFIED` when admin credentials are supplied;
5. optionally seeds `company.company_assets` metadata through `psql`.

Set `COMPANY_PG_DSN` to a PostgreSQL/Neon connection URL to apply [company-assets.seed.sql](shared/img/company-assets.seed.sql). The seed SQL resolves `company_id` by company name. SVG files remain source assets because the current upload validator intentionally accepts raster uploads only.

Demo tax codes use the `DEMO-*` prefix and must never be used as real legal tax codes. The JSON sample is a data source: unverified or list-only vacancies are not automatically fabricated into job postings.

## Neon recruitment JSON seed

To seed the 15 companies and verifiable postings from `shared/img/company-data.json` into the shared Neon database:

```sh
python infrastructure/scripts/seed_json_recruitment_data.py --execute
```

The script is idempotent. It creates deterministic demo recruiter accounts, verified company profiles, Cloudinary logos, `company_assets` metadata, and public `ACTIVE` jobs. It seeds `jobPostings` and `listOnlyPostings`, but excludes `relatedParentCompanyPostings` because those postings are not established as jobs owned by MobiFone MDP.

Use `python infrastructure/scripts/seed_json_recruitment_data.py` first to preview the totals. The demo password is `DemoPass123!`; these accounts are development-only and must not be used in production.

To inspect service health, run `docker compose -f docker-compose.infra.yml ps`. Database volumes are persistent and local to each developer. Removing them with `docker compose -f docker-compose.infra.yml down -v` permanently deletes local database data.

## Password reset email

Auth-service sends password reset links through SMTP. Configure `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, and `FRONTEND_URL` in the repository-root `.env`. The forgot-password API always returns a generic response; the one-time 15-minute reset token is delivered only in the email link, never in the API response or application logs.

## Shared cloud file storage

The currently implemented file-upload endpoints are in profile-service: candidate avatars, CVs, and certificate attachments. All use the shared Cloudinary account and fail if Cloudinary is unavailable. Configure every developer's local `.env` with the same team's `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET`.

Cloudinary stores file contents, not profile-service records. To see the same profiles, avatar, CV, and certificate metadata across team members, their profile-service instances must also connect to the same secured `searchjob_profiles` MongoDB database. Keep both services private and credentials in `.env` or a secret manager, never in Git. CV and certificate files currently use ordinary Cloudinary delivery URLs; do not upload real personal documents until the team's access-control/privacy policy accounts for that.

## Payment provider sandbox setup

The payment service supports VietQR QR generation with optional Casso Flow bank-transfer confirmation, MoMo, and ZaloPay. Select `paymentMethod` as `VIETQR`, `CASSO`, `MOMO`, or `ZALOPAY` on `POST /api/v1/orders`; omitted values default to `VIETQR`. `VIETQR` and `CASSO` both generate the same VietQR QR link. Casso callbacks can confirm orders created with either method.

Configure sandbox credentials as environment variables for the payment-service process:

| Provider | Required settings |
|---|---|
| VietQR + Casso Flow | `VIETQR_BANK_ID`, `VIETQR_ACCOUNT_NO`, `CASSO_WEBHOOK_SECRET`; optionally `VIETQR_ACCOUNT_NAME`, `VIETQR_TEMPLATE` |
| MoMo Sandbox | `MOMO_PARTNER_CODE=MOMO`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`, `MOMO_IPN_URL`; `MOMO_BASE_URL=https://test-payment.momo.vn` |
| ZaloPay Sandbox | `ZALOPAY_APP_ID=2553`, `ZALOPAY_KEY1`, `ZALOPAY_KEY2`; `ZALOPAY_BASE_URL=https://sb-openapi.zalopay.vn`, `ZALOPAY_APP_USER=talentai`, `ZALOPAY_CALLBACK_URL` |

Provider keys in the root `.env.example` are deliberately blank. Configure verified sandbox credentials privately before provider testing; use merchant-issued credentials appropriate to the environment. MoMo creates payments through `https://test-payment.momo.vn/v2/gateway/api/create` and requires the public HTTPS IPN URL `https://<host>/api/v1/webhooks/momo` in `MOMO_IPN_URL`. ZaloPay creates orders through `https://sb-openapi.zalopay.vn/v2/create`; set `ZALOPAY_CALLBACK_URL` to the public HTTPS callback endpoint, or configure the app's default callback in the sandbox merchant portal. For local development, expose the service through an HTTPS tunnel and configure that URL with the provider. VietQR does not require provider callbacks.
For automatic VietQR transfer confirmation, configure a Casso Flow **Webhook V2** integration with `income_only=true`, point it to the public HTTPS URL `https://<host>/api/v1/webhooks/casso`, and set the integration's signing key as `CASSO_WEBHOOK_SECRET` in the payment-service environment. The endpoint verifies Casso's `X-Casso-Signature` (HMAC-SHA512), enforces the configured replay window, requires the transfer description to contain exactly one order code, and checks the received amount against the order. The Casso transaction is idempotently recorded and a `payment.completed` outbox event is emitted. Casso's account API credentials are not used to verify callbacks.

VietQR is a QR format, not a payment processor; it does not send callbacks itself. The legacy `/api/v1/webhooks/vietqr` endpoint now rejects callbacks if `VIETQR_WEBHOOK_SECRET` is unset. `PAYOS` remains a legacy callback alias only and is not a PayOS API integration. MoMo creates payments through `https://test-payment.momo.vn/v2/gateway/api/create` and requires the public HTTPS IPN URL `https://<host>/api/v1/webhooks/momo` in `MOMO_IPN_URL`. ZaloPay creates orders through `https://sb-openapi.zalopay.vn/v2/create`; set `ZALOPAY_CALLBACK_URL` to the public HTTPS callback endpoint, or configure the app's default callback in the sandbox merchant portal. For local development, expose the service through an HTTPS tunnel and configure that URL with the provider.

Casso's integration guidance: [Webhook V2 setup](https://flow.casso.vn/docs/v3/webhook/thiet-lap-webhook-thu-cong/) and [signature verification format](https://github.com/CassoHQ/casso-webhook-v2-verify-signature).

The payment link returned from order creation is for the selected provider. Redirect/return URLs are user navigation only; confirm payment using the order status after the provider's signed callback is processed. Never use sandbox keys in production or commit provider credentials.
