# Application service

This Spring Boot service uses Clean Architecture. The refactor preserves the existing REST API, PostgreSQL schema, gRPC protocol, Kafka events and runtime configuration.

```text
com.searchjob.application
├── domain                     Application aggregate, status rules and business errors
├── application
│   ├── model                  Plain commands, caller context and results
│   ├── port/in                REST/gRPC-facing use-case interface
│   ├── port/out               Persistence, clients, storage, audit and transaction interfaces
│   └── service                Framework-independent use-case implementation
├── adapter
│   ├── in/rest                HTTP validation, authentication mapping and error responses
│   ├── in/grpc                Matching protocol and service authentication
│   ├── out/persistence        JPA entities, domain mapping, JDBC audit/history and transactions
│   ├── out/client             Job gRPC and Profile/Company HTTP integration
│   ├── out/storage            Private Cloudinary resume snapshots
│   └── out/messaging          Scheduled Kafka outbox publishing
└── configuration              Spring composition, security, storage and OpenAPI
```

The domain and application layers depend only on the JDK. Adapters implement outbound ports and call inbound use cases. `UseCaseConfiguration` wires the implementation into Spring. HTTP DTOs translate validated requests into plain application commands; Spring `Authentication` is translated into an `Actor` before entering a use case.

`JobApplication` is a plain domain aggregate. `JobApplicationEntity` retains the existing JPA table/column mappings and `@Version`. `JpaApplicationStore` maps between them and copies the flushed version back to the aggregate before history and event creation.

## Compatibility and transactions

- REST paths, methods, JSON fields, pagination, permissions and business error codes are preserved.
- The Flyway V1 migration is unchanged. No database reset or data migration is needed.
- Submission, withdrawal and status changes write the application, status history and outbox in the same `UnitOfWork`. `SpringUnitOfWork` uses the same transaction manager as JPA/JDBC.
- A failed submission cleans up its copied CV after rollback. An unknown transaction outcome logs the asset for reconciliation without deleting it. Failures before callback registration clean up immediately.
- CV copies and dependent-service calls retain their ordering; job acceptance is checked again after copying the CV.
- Kafka event envelopes/payloads and matching gRPC messages remain compatible. Matching reads use `ApplicationUseCases`, without accessing JPA from the gRPC adapter.
- Stored candidate/job snapshots remain historical data. Missing fields on older applications use the existing response defaults rather than fetching current profile data.

## Validation

Use JDK 21 and Maven, or the bundled Maven wrapper:

```sh
./mvnw test
```

The REST integration suite requires a disposable PostgreSQL database. Set `APP_TEST_DB_URL`, `APP_TEST_DB_USER` and `APP_TEST_DB_PASSWORD`. The database name must start with `application_qa`; create its `application` schema before running tests. Fixtures truncate tables in that schema. Never point these variables at a shared or production database.

To run the tests that do not need PostgreSQL:

```sh
./mvnw -Dtest='!ApplicationApiIntegrationTests' test
```

`CoreArchitectureTests` compiles all domain/application sources with an empty dependency classpath. It fails if these layers acquire Spring, persistence, transport or adapter dependencies. Domain tests cover status transitions, stale versions and withdrawal restrictions. Existing integration tests cover REST behavior, concurrent writes, atomic audit/outbox persistence and CV cleanup; transport/storage tests exercise gRPC authentication, TLS and Cloudinary handling.
