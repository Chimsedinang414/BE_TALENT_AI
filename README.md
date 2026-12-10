# TALENT_AI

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

## Company location administration

Company location administration uses `GET/POST /api/v1/admin/locations`,
`GET/PUT/DELETE /api/v1/admin/locations/{id}`, and
`GET /api/v1/admin/locations/{id}/usage`, all requiring `ADMIN`.
Create/update accepts `{ "name": "Da Nang", "region": "Central" }`.
Names are trimmed and unique ignoring case; blank or omitted regions become null.
Usage returns `{ "locationId": 1, "inUse": true, "companyCount": 5 }` in the
standard `{ code, message, data }` envelope. Counts include suspended companies;
deletion returns `409 LOCATION_IN_USE` while any company references the location.
The public `GET /api/v1/locations` remains available for lookup.
These APIs manage `company.locations`; job locations are a separate catalog.

For an existing PostgreSQL database, apply
`services/company-service/src/main/resources/db/migration/V5__location_admin_management.sql`
as the company schema owner before enabling location writes. Company-service currently
uses Hibernate schema updates and does not run Flyway; this SQL must be applied explicitly.
It adds the database uniqueness guard for concurrent writes and fails if existing names
are ambiguous after trimming and ignoring case. Fresh local/cloud schema scripts include
the same index.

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

The payment service supports **VNPay v2.1.0**, **MoMo**, and **ZaloPay**. Select `paymentMethod` as `VNPAY`, `MOMO`, or `ZALOPAY` on `POST /api/v1/orders`; omitted values default to `VNPAY`. Legacy aliases (`VIETQR`, `BANK`, `BANK_QR`, `PAYOS`) automatically resolve to `VNPAY` for backwards compatibility with older clients.

Configure sandbox credentials as environment variables for the payment-service process (store secrets in `.env`, never commit them):

| Provider | Required settings |
|---|---|
| VNPay v2.1.0 Sandbox | `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`; optional `VNPAY_PAY_URL` (default `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html`), `VNPAY_API_URL` (default `https://sandbox.vnpayment.vn/merchant_webapi/api/transaction`), `VNPAY_RETURN_URL` |
| MoMo Sandbox | `MOMO_PARTNER_CODE=MOMO`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`, `MOMO_IPN_URL`; `MOMO_BASE_URL=https://test-payment.momo.vn` |
| ZaloPay Sandbox | `ZALOPAY_APP_ID=2553`, `ZALOPAY_KEY1`, `ZALOPAY_KEY2`; `ZALOPAY_BASE_URL=https://sb-openapi.zalopay.vn`, `ZALOPAY_APP_USER=talentai`, `ZALOPAY_CALLBACK_URL` |

For automatic VNPay payment confirmation, configure your VNPay merchant portal IPN URL to `https://<host>/api/v1/webhooks/vnpay` (`GET` query string). The endpoint verifies VNPay's HMAC-SHA512 `vnp_SecureHash`, validates `vnp_TmnCode` and `vnp_Amount` (VND × 100), idempotently marks the order `PAID` (or `FAILED`), records the transaction, emits a `payment.completed` outbox event, and responds with VNPay's expected JSON format (`{"RspCode":"00","Message":"Confirm Success"}`). For local sandbox testing without a public tunnel, you can point `returnUrl` to `http://localhost:8000/api/v1/webhooks/vnpay/return` (or forward the return query string to `GET /api/v1/webhooks/vnpay`).

MoMo creates payments through `https://test-payment.momo.vn/v2/gateway/api/create` and requires the public HTTPS IPN URL `https://<host>/api/v1/webhooks/momo` in `MOMO_IPN_URL`. ZaloPay creates orders through `https://sb-openapi.zalopay.vn/v2/create`; set `ZALOPAY_CALLBACK_URL` to the public HTTPS callback endpoint, or configure the app's default callback in the sandbox merchant portal.

The payment link returned from order creation is for the selected provider. Never use sandbox keys in production or commit provider credentials.


### Company subscriptions and hot job postings

Subscription checkout now binds the beneficiary company server-side and captures the
purchased plan terms. BASIC includes 10 and PRO 50 hot-job activations per billing period;
FREE includes none. Request promotion with `POST /api/v1/recruiter/jobs/{id}/hot` and a UUID
`Idempotency-Key`, poll the same URL with GET, and filter public jobs with `hotOnly=true`.
See the [API contract](contracts/company-subscriptions.openapi.yaml) and
[rollout, policies and PostgreSQL test runner](tests/hot-jobs/README.md).
