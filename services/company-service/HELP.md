# Getting Started

### Company service architecture

The service follows Clean Architecture. Dependencies point toward the core:

```text
adapter/in/web -> application/port/in -> application/service -> application/port/out
                                               |
                                               v
                                             domain

adapter/out implements application/port/out
configuration wires implementations and applies Spring policies
```

- `domain`: ordinary Java models, enums and business failures. No Spring, JPA or HTTP dependencies.
- `application`: use cases, input/output models and ports for persistence, storage, audit, events and transaction execution. This layer also compiles with only the JDK.
- `adapter/in`: HTTP controllers, request validation, JWT security and mapping from multipart files and servlet metadata into application models.
- `adapter/out`: JPA entities/repositories, domain mapping, Cloudinary, tax lookup, audit persistence, the event outbox and Kafka publishing.
- `configuration`: application wiring and Spring use-case subclasses that preserve transaction and cache policies. Controllers inject input ports rather than these concrete classes.

HTTP request validation stays on the web DTOs. `RequestMapper` converts validated requests into application input models. Application response records retain their existing JSON field names. `WebMapping` converts internal pagination results back to Spring `Page` at the HTTP boundary, preserving the existing public/report/audit response format and the separate admin company page format.

JPA entities retain the existing table, column, relationship, ID, timestamp and optimistic version mappings. Database migrations, gateway routes, service configuration and event topics/payloads are unchanged. Domain objects are detached from JPA; persistence adapters map them explicitly and return generated IDs, timestamps and versions after saving.

Company verification and industry deletion write their outbox records in the same transaction as the aggregate changes. Image replacement uses the `Transactions` port for separate database transactions, compensates failed saves by removing the new upload, and removes the previous image only after commit. Document storage retains its existing fallback behavior.

When adding a use case, declare its contract in `application/port/in`, implement it in `application/service`, and add outbound capabilities through `application/port/out`. Apply transaction/cache annotations in `configuration/usecase`; keep framework imports out of the core. New HTTP endpoints belong in the web adapter, with explicit request mapping.

Run `mvn clean test` from this directory with JDK 21 or later. `CoreArchitectureTests` compiles the core without external libraries. Compatibility tests cover pagination, cache invalidation, outbox rollback and optimistic locking; the existing tests cover the HTTP API, JPA mappings, reports, documents and image upload/cleanup behavior. Tests use H2 and mocked image storage; they do not replace deployment integration checks against PostgreSQL, Kafka or Cloudinary.

### Reference Documentation

For further reference, please consider the following sections:

* [Official Apache Maven documentation](https://maven.apache.org/guides/index.html)
* [Spring Boot Maven Plugin Reference Guide](https://docs.spring.io/spring-boot/4.1.2/maven-plugin)
* [Create an OCI image](https://docs.spring.io/spring-boot/4.1.2/maven-plugin/build-image.html)
* [Spring Data JPA](https://docs.spring.io/spring-boot/4.1.2/reference/data/sql.html#data.sql.jpa-and-spring-data)
* [Validation](https://docs.spring.io/spring-boot/4.1.2/reference/io/validation.html)
* [Spring Web](https://docs.spring.io/spring-boot/4.1.2/reference/web/servlet.html)

### Guides

The following guides illustrate how to use some features concretely:

* [Accessing Data with JPA](https://spring.io/guides/gs/accessing-data-jpa/)
* [Validation](https://spring.io/guides/gs/validating-form-input/)
* [Building a RESTful Web Service](https://spring.io/guides/gs/rest-service/)
* [Serving Web Content with Spring MVC](https://spring.io/guides/gs/serving-web-content/)
* [Building REST services with Spring](https://spring.io/guides/tutorials/rest/)

### Maven Parent overrides

Due to Maven's design, elements are inherited from the parent POM to the project POM.
While most of the inheritance is fine, it also inherits unwanted elements like `<license>` and `<developers>` from the
parent.
To prevent this, the project POM contains empty overrides for these elements.
If you manually switch to a different parent and actually want the inheritance, you need to remove those overrides.

