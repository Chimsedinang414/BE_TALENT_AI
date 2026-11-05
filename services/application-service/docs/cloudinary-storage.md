# CV snapshots on Cloudinary

Application now consumes the same Resume metadata as Profile: `id`, `userId`,
`fileUrl`, `storageProvider`, `cloudinaryPublicId`, `fileName`, `contentType`,
`sizeBytes`, and `version`. All CV snapshots use Cloudinary.

## Configuration

Use the same Cloudinary product environment as Profile and set:

```dotenv
CLOUDINARY_CLOUD_NAME=
CLOUDINARY_API_KEY=
CLOUDINARY_API_SECRET=
CLOUDINARY_FOLDER_PREFIX=searchjob
```

These variables exist in both the repository and service `.env.example`. Copy the
service example to `services/application-service/.env` and fill its credentials.
Running from `services/application-service` imports root `.env` first, then the
service `.env` as overrides. Process environment variables take precedence. When running
the JAR elsewhere, supply environment variables or a Spring config location.
Do not commit credentials. The Cloudinary account must permit fetching/delivery
of the PDF/DOCX files uploaded by Profile.

Job gRPC configuration remains required independently of storage:
`JOBS_GRPC_SERVICE_TOKEN`, `JOB_GRPC_HOST`, `JOB_GRPC_PORT` and TLS trust settings.
Job Posting now provides both RPCs; configure matching transport and credentials
on its server and the Application client before running the complete apply flow.

## File lifecycle

1. Profile returns the candidate-owned CV metadata over its authenticated REST API.
2. Application validates ownership, provider, MIME type, version, size (up to 5 MiB)
   and the HTTPS raw-upload URL for the configured Cloudinary cloud. Arbitrary
   hosts, query strings and unrelated public IDs are rejected.
3. Cloudinary fetches the Profile URL and uploads a separate `raw`, `authenticated`
   asset at `<prefix>/applications/<application-id>/resume.pdf` (or `.docx`).
   Overwrite is disabled. The result's public ID, type and byte count are checked.
4. Application persists this new public ID in the `resume_object_key`
   column. No public snapshot URL is
   included in the application response.
5. Authorized candidate/recruiter requests receive a signed raw download URL with
   an explicit five-minute expiry. The original Profile file can be deleted
   without deleting the application snapshot.
6. Upload failures and DB rollbacks attempt to remove the snapshot. Failed cleanup
   is logged for reconciliation. A database outcome that cannot be determined is
   logged without deleting an asset that might belong to a committed application.

Cloudinary supports [uploading a remote URL as a raw asset](https://cloudinary.com/documentation/upload_parameters)
and [time-limited private downloads](https://cloudinary.com/documentation/control_access_to_media).

## Database

`resume_object_key` stores the Cloudinary public ID of the snapshot. No provider
column or compatibility branch is needed. Flyway V1 is unchanged; the temporary
V2 provider migration was only exercised in the disposable QA database and has
been removed before deployment. No application database data was deleted.

## Verification

Run the storage/gRPC tests without a DB:

```powershell
.\mvnw.cmd '-Dtest=ResumeStorageTests,JobClientTransportTests' test
```

The complete suite additionally requires `APP_TEST_DB_URL`, `APP_TEST_DB_USER`,
and `APP_TEST_DB_PASSWORD`. Use an isolated PostgreSQL database with a name starting
with `application_qa`, and a schema `application` owned by the QA role. Tests reset
its application tables. Run `mvn test` using JDK 21.

Validation on 05/11/2026: `clean verify` passed all 30 tests (19 API integration,
4 gRPC transport, 7 storage) and packaged the application JAR. Flyway V1 ran on a
new QA database. QA database and role were removed afterward. API tests use real
PostgreSQL and mock the Cloudinary SDK boundary;
storage tests exercise actual SDK signing without network requests. No production
Cloudinary upload/download has been performed by this validation.

`scripts/smoke_integration.py` now targets running local QA services using real
Profile/Cloudinary metadata. It creates and
withdraws an application; use a candidate/job pair that has never applied before.
It does not delete the original CV. See the script docstring for required variables.
