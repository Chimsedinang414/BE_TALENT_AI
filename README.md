# TALENT_AI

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

To inspect service health, run `docker compose -f docker-compose.infra.yml ps`. Database volumes are persistent and local to each developer. Removing them with `docker compose -f docker-compose.infra.yml down -v` permanently deletes local database data.

## Shared cloud file storage

The currently implemented file-upload endpoints are in profile-service: candidate avatars and CVs. Both use Cloudinary. Configure every developer's local `.env` with the same team's `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET`; keep `STORAGE_PRIMARY_PROVIDER=CLOUDINARY` and `STORAGE_FALLBACK_ENABLED=false`. With fallback disabled (the default), a Cloudinary error fails the upload instead of storing a CV on that developer's local MinIO.

Cloudinary stores file contents, not profile-service records. To see the same profiles, avatar metadata, and CV list across team members, their profile-service instances must also connect to the same secured `searchjob_profiles` MongoDB database. Keep both services private and credentials in `.env` or a secret manager, never in Git. CV raw assets currently use ordinary Cloudinary delivery URLs; do not upload real personal CVs until the team's access-control/privacy policy accounts for that.

## Payment provider sandbox setup

The payment service supports PayOS, MoMo, and ZaloPay. Select the provider per order by sending `paymentMethod` as `PAYOS`, `MOMO`, or `ZALOPAY` to `POST /api/v1/orders`; omitted values default to PayOS. The selected provider is saved on the order and determines which signed webhook is accepted.

Configure sandbox credentials as environment variables for the payment-service process:

| Provider | Required settings |
|---|---|
| PayOS | `PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY`; optionally `PAYOS_BASE_URL` |
| MoMo | `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`, `MOMO_IPN_URL`; `MOMO_BASE_URL` defaults to `https://test-payment.momo.vn` |
| ZaloPay | `ZALOPAY_APP_ID`, `ZALOPAY_KEY1`, `ZALOPAY_KEY2`; `ZALOPAY_BASE_URL` defaults to `https://sb-openapi.zalopay.vn` |

Use the sandbox credentials issued by each provider ([MoMo integration guide](https://developers.momo.vn/v3/docs/payment/api/collection/), [ZaloPay integration guide](https://docs.zalopay.vn/docs/guides/payment-api/overview/)). MoMo requires the public HTTPS IPN URL `https://<host>/api/v1/webhooks/momo` in `MOMO_IPN_URL`. Configure `https://<host>/api/v1/webhooks/zalopay` as the callback URL in the ZaloPay merchant portal. For local development, expose the service through an HTTPS tunnel and configure that tunnel URL with the provider. PayOS continues to send callbacks to `/api/v1/webhooks/payos`.

The payment link returned from order creation is for the selected provider. Redirect/return URLs are user navigation only; confirm payment using the order status after the provider's signed callback is processed. Never use sandbox keys in production or commit provider credentials.