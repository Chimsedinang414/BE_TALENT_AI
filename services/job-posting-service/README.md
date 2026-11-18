# Job Posting Service

Spring Boot, Java 21, PostgreSQL. REST API quản lý vòng đời tin tuyển dụng, public search, saved jobs và danh mục. gRPC nội bộ hỗ trợ `GetJobStatus` và `GetJobSnapshot` cho Application Service, dùng TLS và `JOBS_GRPC_SERVICE_TOKEN`. Payment/quota và Kafka/outbox chưa triển khai.

1. Chuẩn bị database có schema `jobs`; cấu hình DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET. Tài khoản migration dùng MIGRATION_DB_USERNAME/MIGRATION_DB_PASSWORD khi runtime user không có quyền CREATE.
2. Dùng JDK 21 và chạy `.\mvnw.cmd spring-boot:run`. Mặc định HTTP 3004, Company Service ở http://localhost:3003.
3. Kiểm tra GET `/health`, `/ready`; danh mục GET `/api/v1/job-categories`, `/api/v1/skills`.
4. Tạo draft bằng JWT recruiter; PUT nội dung rồi publish bằng version mới nhất. Publish cần công ty VERIFIED, không kiểm tra payment/quota.

Chi tiết cấu hình và test: [database-and-running.md](docs/database-and-running.md).

Danh sách API, request mẫu, quyền, trạng thái và lỗi: [api.md](docs/api.md).

Lý do lựa chọn và trade-off: [design-decisions.md](docs/design-decisions.md).

Hợp đồng chuẩn ở `contracts/openapi.yaml` tính từ root repo, bản sao service ở [docs/openapi.yaml](docs/openapi.yaml). Kế hoạch và các giới hạn nghiệm thu: [completion-plan.md](docs/completion-plan.md). Báo cáo từng giai đoạn: [docs/reports](docs/reports).
