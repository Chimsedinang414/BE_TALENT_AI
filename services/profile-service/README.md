# Profile Service

Spring Boot 3 / Java 21 service for candidate profile data, stored in the `searchjob_profiles` MongoDB database.

All candidate routes require a valid bearer JWT signed with the same `JWT_SECRET` as auth-service. The JWT subject is the owning user ID; a profile is created on its first read using the token's `email` and `displayName` claims.

## API

- `GET`, `PUT /api/v1/candidate/profile`
- `GET`, `PUT /api/v1/candidate/skills` (`PUT` body: `{"skills":["Java"]}`)
- `GET`, `POST /api/v1/candidate/education`; `PUT`, `DELETE /api/v1/candidate/education/{id}`
- `GET`, `POST /api/v1/candidate/experience`; `PUT`, `DELETE /api/v1/candidate/experience/{id}`
- `GET`, `POST /api/v1/candidate/certificates`; `DELETE /api/v1/candidate/certificates/{id}`
- `POST /api/v1/candidate/certificates/{id}/attachment` (multipart field `file`: PDF/JPEG/PNG/WEBP/GIF, up to 5 MB); `DELETE /api/v1/candidate/certificates/{id}/attachment`
- `GET`, `POST /api/v1/cvs`; `GET`, `DELETE /api/v1/cvs/{id}`
- `GET /api/v1/cvs/{id}/versions`; upload a version with `POST /api/v1/cvs/{id}/versions`
- `PATCH /api/v1/cvs/{id}/default`

Avatar, CV, and certificate attachment uploads use the shared Cloudinary account. CV uploads use multipart field `file` and accept PDF/DOCX up to 5 MB. Certificate attachments accept PDF/JPEG/PNG/WEBP/GIF up to 5 MB. Profile, education, experience, certificate, and CV metadata live in MongoDB collections owned by this service. Apply `V002__profile_certificate_attachments.js` and `V003__profile_job_preferences.js` through the root README's MongoDB migration command to initialize certificate storage and the new profile preference fields.

Successful reads and updates return `{ "success": true, "data": ... }`. Deletes and setting the default CV return `204 No Content`.

`PUT /api/v1/candidate/profile` also accepts the candidate's job preferences. Industry, location, seniority, and employment type lists support up to 3, 5, 5, and 5 values respectively. `workMode` uses the same values as job-service: `ONSITE`, `HYBRID`, or `REMOTE`. Salary values are stored in VND; the UI can display them in millions. `desiredLocation` remains supported for older clients and mirrors the first value in `desiredLocations`.

```json
{
  "desiredIndustries": ["IT Phần cứng - Mạng", "IT Phần mềm", "Ngân hàng"],
  "experienceLevel": "UNDER_1_YEAR",
  "desiredJobTitle": "Digital marketing",
  "minDesiredSalary": 15000000,
  "maxDesiredSalary": 20000000,
  "currency": "VND",
  "salaryNegotiable": false,
  "desiredLocations": ["Đà Nẵng"],
  "currentSeniorityLevels": ["Mới tốt nghiệp"],
  "employmentTypes": ["Freelance"],
  "workMode": "HYBRID",
  "workPreferences": {
    "hybrid": false,
    "thirteenthMonthSalary": true,
    "healthInsurance": true
  }
}
```

## Configuration

### Internal application snapshot gRPC

`searchjob.profile.v1.ProfileService/GetApplicationProfileSnapshot` aggregates candidate profile,
education, experience, certificates, and metadata for the exact `resume_id` selected by the candidate.
It requires Application's `x-service-token` credential and the candidate JWT in `authorization` metadata;
the requested user must match the JWT subject and the caller must have the `CANDIDATE` role.
Profile lazy creation and avatar fallback reuse the HTTP use cases. This aggregation does not provide
a database transaction spanning all profile collections.

For JVM startup, set `PROFILE_GRPC_ENABLED=true`, `PROFILE_GRPC_PORT=50052`, and
`PROFILE_GRPC_SERVICE_TOKEN` (at least 32 random characters, identical to Application).
The listen address defaults to `127.0.0.1`; set `PROFILE_GRPC_BIND_HOST=0.0.0.0` in containers.
TLS requires both `PROFILE_GRPC_TLS_CERTIFICATE` and `PROFILE_GRPC_TLS_PRIVATE_KEY`.
Only for local development, set `PROFILE_GRPC_ALLOW_PLAINTEXT=true` on both services and clear TLS files.
Compose enables the server on its internal network. Build this image from repository root:
`docker build -f services/profile-service/Dockerfile -t profile-service .`.

Run ordinary tests with `mvn test`. The administrative `MongoAtlasInitTest` is opt-in through
`RUN_MONGO_ATLAS_INIT=true`; it creates collections/indexes in the configured databases.

For local development, copy `.env.example` to `.env` at the repository root and start the local infrastructure with `docker compose -f docker-compose.infra.yml up -d`. Each developer gets their own local database volume; the MongoDB bootstrap creates this service's database and restricted user on first initialization. To share profile and CV metadata, configure all team members to use the same secured MongoDB database as well as the same Cloudinary account.

Configure `PROFILE_DB_HOST`, `PROFILE_DB_PORT`, `PROFILE_DB_NAME`, `PROFILE_DB_USER`, and `PROFILE_DB_PASSWORD`; `JWT_SECRET` must match auth-service. Configure `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET` for all avatar, CV, and certificate uploads. Uploads use Cloudinary only and fail if Cloudinary is unavailable. Version MongoDB schema changes under `infrastructure/scripts/db-init/` and apply them using the migration command in the root README. Run that command after pulling the profile preference fields so migration `V003__profile_job_preferences.js` updates MongoDB's profile validator. Never commit database data or credentials.

CVs and certificate files may contain personal information. Cloudinary delivery URLs are currently ordinary URLs, so treat them as accessible to anyone who obtains them; do not upload real personal documents until the Cloudinary access policy and application authorization meet your team's privacy requirements.
