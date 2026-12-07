# Application service

This service uses CQRS: PostgreSQL for commands and Debezium ? Kafka ? Elasticsearch for every read workflow. See [CQRS.md](CQRS.md) for startup, recovery, consistency behavior and end-to-end tests.

The service follows the four Clean Architecture layers. Each workflow has a focused input boundary and interactor. Presenters implement an output boundary owned by the use-case layer. Infrastructure implements the data-access and external-service interfaces required by use cases.

```text
com.searchjob.application
|-- domain                         Entities and business rules
|   |-- JobApplication             Status transitions and version checks
|   |-- ApplicationStatus
|   `-- ApplicationException       Failure categories; no HTTP status codes
|-- usecase                        Application-specific business rules
|   |-- boundary                   Per-workflow input boundaries and OutputBoundary
|   |-- interactor                 One implementation per workflow; shared access policy
|   |-- model                      Plain input commands and output data
|   `-- gateway                    Persistence, services, audit and transaction interfaces
|-- interfaceadapter               Controllers and presenters
|   |-- controller/rest            Request validation and caller-to-input translation
|   |-- controller/grpc            Matching request translation
|   |-- presenter/rest             HTTP views, envelopes, legacy defaults and failure mapping
|   `-- presenter/grpc             Use-case output to protobuf response
`-- infrastructure                 Frameworks, drivers and composition
    |-- configuration              Spring wiring, security and OpenAPI
    |-- persistence                JPA/JDBC, entity mapping and transactions
    |-- client                     HTTP/gRPC clients and gateway implementations
    |-- storage                    Cloudinary resume snapshot driver
    |-- messaging                  Kafka outbox publisher
    |-- grpc                       Server lifecycle, TLS and service authentication
    `-- web                        Operational health/readiness endpoints
```

## Workflows and dependency direction

Recruiter dashboard statistics are documented in [RECRUITER_DASHBOARD.md](RECRUITER_DASHBOARD.md):
`GET /api/v1/recruiter/dashboard/summary` and
`GET /api/v1/recruiter/dashboard/application-trends?period=6m`.
The two additional query boundaries are `GetRecruiterSummary` and `GetRecruiterApplicationTrends`.

The nine input boundaries are `SubmitApplication`, `ListCandidateApplications`, `ListRecruiterApplications`, `GetApplicationDetail`, `GetApplicationHistory`, `DownloadApplicationResume`, `WithdrawApplication`, `UpdateApplicationStatus` and `GetApplicationMatchInput`. Each has its own `Input` data and a corresponding `*Interactor`; there is no combined `ApplicationService` or `ApplicationUseCases` facade.

Submission follows this call flow:

```text
ApplicationController
    -> SubmitApplication.execute(Input, OutputBoundary)
        -> SubmitApplicationInteractor
            -> JobApplication + usecase.gateway interfaces
        -> OutputBoundary.present(ApplicationData)
            -> ApplicationPresenter
                -> Envelope<ApplicationView>
```

The controller knows the input boundary, not its implementation. The interactor knows the output boundary, not the REST/gRPC presenter. A synchronous generic output boundary lets presenters return their transport views without mutable request state in singleton beans. Presentation happens after the operation and any transaction finish.

`domain` depends only on the JDK. `usecase` depends on `domain` and the JDK. `interfaceadapter` depends inward and does not import `infrastructure`. The Spring composition root constructs each interactor. Controller/presenter classes use Spring and protocol libraries at the external boundary; entities and use cases are framework independent.

Gateway interfaces are retained for dependency inversion: business policy still needs separation from databases and external services. The earlier ports/adapters layout has been replaced with explicit workflow orchestration, input/output boundaries, separate output data and transport presenters.

## Compatibility and transactions

Submission calls Profile's `GetApplicationProfileSnapshot` RPC once through `GrpcProfileGateway`.
The response contains the selected resume's metadata and candidate profile, education, experience,
and certificates. Application retains the existing JSON snapshot fields, null values, timestamp,
Cloudinary copy, and rollback cleanup. Company ownership checks still use REST through `CompanyClient`.

Set `PROFILE_GRPC_HOST`, `PROFILE_GRPC_PORT` (default `50052`), and `PROFILE_GRPC_SERVICE_TOKEN`
(same random token of at least 32 characters on both services). Each call also forwards the candidate JWT.
`PROFILE_GRPC_TIMEOUT` defaults to `PT5S`; channels are reused and calls are not retried.
TLS is the JVM default: use `PROFILE_GRPC_CA_CERTIFICATE` for a private CA. For local development,
explicitly set `PROFILE_GRPC_ALLOW_PLAINTEXT=true` on both services. Compose uses the internal
service network and requires `PROFILE_GRPC_SERVICE_TOKEN` in `.env`.

- REST paths, methods, JSON fields, pagination, permissions and error codes remain unchanged. `FailurePresenter` maps failure categories to HTTP status codes.
- REST records and `{ success, data }` envelopes belong to presenters. Legacy snapshot defaults are applied there, without changing stored snapshots or gRPC snapshot data.
- Use-case output contains plain values, without exposing a domain aggregate or persistence entity to controllers.
- Flyway V2 enables full replica identity for CDC, including unchanged JSONB/TOAST snapshots. Existing PostgreSQL volumes are preserved. Kafka Connect and Elasticsearch configuration are documented in CQRS.md.
- Submission, withdrawal and status changes write application/history/outbox in one `UnitOfWork`. The JPA driver retains `@Version` and copies the flushed version back before audit/event creation.
- Submission retains both job checks, CV copy ordering, rollback cleanup, and reconciliation logging for an unknown transaction outcome.
- Matching gRPC messages and Kafka event envelopes/payloads remain compatible.

## Validation

Use JDK 21 and Maven or the bundled wrapper:

```sh
./mvnw clean test
```

The REST integration suite requires disposable PostgreSQL, Kafka, Debezium and Elasticsearch instances. Use `powershell -ExecutionPolicy Bypass -File tests/cqrs/run-tests.ps1` from repository root to provision them automatically. For a manual run, set `APP_TEST_DB_URL`, `APP_TEST_DB_USER`, `APP_TEST_DB_PASSWORD`, `APP_TEST_KAFKA_BROKERS`, `APP_TEST_CONNECT_URL` and `APP_TEST_ELASTICSEARCH_URL`. The database name must start with `application_qa`; create its `application` schema before running tests. Fixtures truncate tables in that schema. Never point these variables at a shared or production database.

To run unit/architecture/transport tests without the CQRS infrastructure:

```sh
./mvnw -Dtest='!ApplicationApiIntegrationTests' test
```

Architecture tests compile the domain independently, compile domain/use cases with only the JDK, and check that interface adapters do not import infrastructure. Interactor tests exercise presentation after transaction completion, stale-version rejection, caller isolation and CV cleanup after rollback. Existing REST, gRPC, TLS and storage tests verify external compatibility, concurrent writes and atomic persistence.

## Read/write separation

`ApplicationCommandStore` loads and saves aggregates through JPA. `ApplicationQueries` reads immutable values from Elasticsearch. Query interactors and the access policy never load `JobApplication`. CV download takes a `ResumeReference`. The CDC consumer indexes committed database changes and commits Kafka offsets after successful projection; duplicates and stale events are guarded by WAL LSN external versions. Business outbox messages remain unchanged.
