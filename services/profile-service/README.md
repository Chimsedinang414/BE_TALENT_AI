# Profile Service

Spring Boot 3 / Java 21 service for candidate profile data, stored in the `searchjob_profiles` MongoDB database.

All candidate routes require a valid bearer JWT signed with the same `JWT_SECRET` as auth-service. The JWT subject is the owning user ID; a profile is created on its first read using the token's `email` and `displayName` claims.

## API

- `GET`, `PUT /api/v1/candidate/profile`
- `GET`, `PUT /api/v1/candidate/skills` (`PUT` body: `{"skills":["Java"]}`)
- `GET`, `POST /api/v1/candidate/education`; `PUT`, `DELETE /api/v1/candidate/education/{id}`
- `GET`, `POST /api/v1/candidate/experience`; `PUT`, `DELETE /api/v1/candidate/experience/{id}`
- `GET`, `POST /api/v1/candidate/certificates`; `DELETE /api/v1/candidate/certificates/{id}`
- `GET`, `POST /api/v1/cvs`; `GET`, `DELETE /api/v1/cvs/{id}`
- `GET /api/v1/cvs/{id}/versions`; upload a version with `POST /api/v1/cvs/{id}/versions`
- `PATCH /api/v1/cvs/{id}/default`

Avatar uploads and CV uploads use the shared Cloudinary account. CV uploads use multipart field `file` and accept PDF/DOCX up to 5 MB. Profile, education, experience, certificate, and CV metadata live in MongoDB collections owned by this service.

Successful reads and updates return `{ "success": true, "data": ... }`. Deletes and setting the default CV return `204 No Content`.

## Configuration

For local development, copy `.env.example` to `.env` at the repository root and start the local infrastructure with `docker compose -f docker-compose.infra.yml up -d`. Each developer gets their own local database volume; the MongoDB bootstrap creates this service's database and restricted user on first initialization. To share profile and CV metadata, configure all team members to use the same secured MongoDB database as well as the same Cloudinary account.

Configure `PROFILE_DB_HOST`, `PROFILE_DB_PORT`, `PROFILE_DB_NAME`, `PROFILE_DB_USER`, and `PROFILE_DB_PASSWORD`; `JWT_SECRET` must match auth-service. Configure `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET` for uploads. `STORAGE_PRIMARY_PROVIDER` defaults to `CLOUDINARY`; `STORAGE_FALLBACK_ENABLED` defaults to `false` so an upload fails rather than silently landing in a developer's local MinIO when Cloudinary is unavailable. Set fallback to `true` only when local/S3 fallback is explicitly acceptable. Version MongoDB schema changes under `infrastructure/scripts/db-init/` and apply them using the migration command in the root README. Never commit database data or credentials.

CVs may contain personal information. Cloudinary raw uploads currently use ordinary delivery URLs, so treat those URLs as accessible to anyone who obtains them; do not upload real CVs until the Cloudinary access policy and application authorization meet your team's privacy requirements.
