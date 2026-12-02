# Job Posting Service

## Publishing

Creating a job still saves a draft. Publishing a valid job for a verified company
changes it directly to `ACTIVE` and records its first `publishedAt`; no admin
approval is required. Existing `PENDING_REVIEW` and `REJECTED` jobs can be published
using their current version and the same validation. Admin hide/soft-delete and
report moderation remain available. Search visibility follows the existing CQRS
projection delay when Elasticsearch is enabled.

## Architecture

The service follows Clean Architecture with dependencies pointing inward:

```text
domain/          Business models, enums and lifecycle policy; no Spring/JPA dependencies
application/     Use case interfaces/services, input models, results and outbound ports
presentation/    REST controllers/validated DTOs, error handling and gRPC mapping
infrastructure/ JPA entities/repositories/mappers, HTTP client, Kafka, scheduling and Spring configuration
```

REST DTOs map validated input into application models using `toApplication()`.
Controllers inject use case interfaces. Application services depend on repository
and integration ports; infrastructure adapters implement those ports. JPA entities
are separate from domain objects and retain the existing table/column mappings.

`infrastructure/configuration/Managed*Service` supplies Spring transaction and cache
boundaries around the plain application services. Transactions cover the complete
use case, including graph mapping and optimistic version checks. gRPC queries retain
repeatable-read isolation; category cache invalidation runs after commit.

REST routes, JSON fields, gRPC protobuf contracts and Flyway migrations remain unchanged.
Redis keys use the `job-posting:v2:` prefix so existing serialized cache values from
the previous Java packages cannot break reads during deployment. Entries warm up again normally.
`CleanArchitectureTests` guards the dependency direction. Integration tests require a
disposable PostgreSQL database; the gRPC tests require its name to start with `jobs_qa`.

Spring Boot, Java 21, PostgreSQL. REST API quản lý vòng đời tin tuyển dụng, public search, saved jobs và danh mục. gRPC nội bộ hỗ trợ `GetJobStatus` và `GetJobSnapshot` cho Application Service, dùng TLS và `JOBS_GRPC_SERVICE_TOKEN`. Payment/quota và Kafka/outbox chưa triển khai.

1. Chuẩn bị database có schema `jobs`; cấu hình DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET. Tài khoản migration dùng MIGRATION_DB_USERNAME/MIGRATION_DB_PASSWORD khi runtime user không có quyền CREATE.
2. Dùng JDK 21 và chạy `.\mvnw.cmd spring-boot:run`. Mặc định HTTP 3004, Company Service ở http://localhost:3003.
3. Kiểm tra GET `/health`, `/ready`; danh mục GET `/api/v1/job-categories`, `/api/v1/skills`.
4. Tạo draft bằng JWT recruiter; PUT nội dung rồi publish bằng version mới nhất. Publish cần công ty VERIFIED, không kiểm tra payment/quota.

Chi tiết cấu hình và test: [database-and-running.md](docs/database-and-running.md).

Danh sách API, request mẫu, quyền, trạng thái và lỗi: [api.md](docs/api.md).

Lý do lựa chọn và trade-off: [design-decisions.md](docs/design-decisions.md).

Hợp đồng chuẩn ở `contracts/openapi.yaml` tính từ root repo, bản sao service ở [docs/openapi.yaml](docs/openapi.yaml). Kế hoạch và các giới hạn nghiệm thu: [completion-plan.md](docs/completion-plan.md). Báo cáo từng giai đoạn: [docs/reports](docs/reports).
