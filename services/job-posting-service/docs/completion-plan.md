# Kế hoạch hoàn thiện Job Posting Service

Ngày lập: 30/10/2026. Phạm vi khảo sát: mã nguồn hiện tại trong working tree, gồm cả thay đổi đang làm dở của developer.

## 1. Mục tiêu và phạm vi

Hoàn thiện service để recruiter quản lý tin của công ty mình; ứng viên tìm kiếm, xem và lưu việc làm; Application Service kiểm tra được tin còn nhận hồ sơ; các service khác nhận được sự kiện thay đổi tin.

Chia thành hai mốc bàn giao:

- **Mốc A — MVP tích hợp FE:** schema và migration ổn định, xác thực/phân quyền, CRUD tin, vòng đời tin, tìm kiếm/lọc/phân trang, saved jobs, tài liệu và kiểm thử API.
- **Mốc B — hoàn thiện tích hợp hệ thống:** gRPC, Kafka/outbox, đối soát hạn mức gói dịch vụ, vận hành Docker/health/readiness và kiểm thử liên service.

Không đưa nghiệp vụ nộp hồ sơ, quản lý trạng thái ứng tuyển hoặc phân tích JD bằng AI vào service này. Các phần đó thuộc Application Service và AI Matching Service.

## 2. Hiện trạng đã kiểm tra

Các đường dẫn dưới đây tính từ `services/job-posting-service/`, trừ đường dẫn ghi rõ tính từ root repo.

| Thành phần | Hiện có | Công việc còn thiếu |
| --- | --- | --- |
| Build | `pom.xml` khai báo Java 21, Spring Boot parent `4.1.2`, JPA, Validation, WebMVC, PostgreSQL, Lombok | Xác minh resolve dependency/build; bổ sung dependency theo từng giai đoạn |
| Model | `JobPost`, `JobCategory`, `Skill`, bảng nối skill và các enum | Chuẩn hóa schema, field, timestamp, trạng thái và ràng buộc |
| Repository | 4 interface `JpaRepository` | Query theo chủ sở hữu, soft delete, public visibility và bộ lọc |
| Request | `dto/request/JobPostCreationRequest.java` | Class đang trống; chưa có validation, response DTO và mapper |
| API/nghiệp vụ | Chưa thấy controller/service/security/exception handler | Xây dựng đầy đủ |
| Database | `application.yaml` trỏ `searchjob_jobs`, schema `jobs`, cổng PostgreSQL `15432`; HTTP `3004` | Migration bảng nghiệp vụ, seed và cấu hình theo môi trường |
| Kiểm thử | Một test `contextLoads()` | Test nghiệp vụ, repository PostgreSQL, API và contract |
| Contract dùng chung | Root repo có proto, schema event, registry, mã lỗi | Chưa có triển khai gRPC/Kafka trong service |

### Những điểm phải xử lý trước khi viết CRUD

1. `JobPost` dùng schema `job_posting`, trong khi bảng nối dùng `jobs` và datasource cũng chọn `jobs`. `JobCategory`/`Skill` chưa khai báo schema rõ ràng. Chọn thống nhất `jobs`, phù hợp script hạ tầng hiện có.
2. `PostStatus` hiện có `PENDING`, `REJECTED`, `DRAFT`, `PUBLISHED`, `EXPIRED`; proto/event dùng `draft`, `active`, `paused`, `closed`, `expired`. Cần chốt mapping hoặc đổi enum trước khi phát event.
3. `ExperienceLevel` hiện có `FRESHER`, `EXPERT` nhưng event có `mid`, `lead`, `manager`; `JobPost` chưa có field experience level. Không serialize enum trực tiếp khi chưa thống nhất contract.
4. `JobPost.salary` là `Integer` đơn; contract event có `salary_min`/`salary_max`, quy tắc FE yêu cầu tiền dạng `Long` hoặc `BigDecimal`. Model cũng chưa có location để lọc và tạo snapshot.
5. Timestamp đang là `LocalDateTime`; quy tắc repo yêu cầu ISO-8601 UTC và `Instant`.
6. `companyId` có sẵn nhưng chưa có cơ chế chứng minh người gọi được quản lý công ty đó. Không coi UUID do client gửi lên là bằng chứng sở hữu.
7. Root `infrastructure/scripts/db-init/01_init_postgres.sql` đã tạo `jobs.outbox`; migration phải tiếp nhận bảng này, tránh tạo trùng. User `svc_jobs` được cấp quyền DML/USAGE, chưa được cấp CREATE schema: migration cần tài khoản triển khai riêng hoặc script chạy đúng quyền.
8. `.agents/rules/talent-ai-overview.md` yêu cầu lấy `contracts/openapi.yaml` làm nguồn hợp đồng API, nhưng file này **chưa có trong checkout đã kiểm tra**. Phải bổ sung/đồng bộ contract trước khi coi API là tương thích FE.
9. Quy tắc FE và `shared/errors/error-codes.json` đang lệch nhau: `VALIDATION_FAILED` so với `VALIDATION_ERROR`, `JOB_CLOSED` HTTP 400 so với 410. Chốt ở contract, có mapping riêng cho từng giao diện nếu cần; không tự chọn rải rác trong controller.

Đây là nhận xét từ đọc source; chưa chạy build, test hoặc xác minh database đang chạy.

## 3. Các quyết định thiết kế cần chốt ở đầu việc

| Chủ đề | Đề xuất triển khai | Điều kiện chốt |
| --- | --- | --- |
| API FE | JSON camelCase; nhóm public `/api/v1/jobs`, recruiter `/api/v1/recruiter/jobs`, candidate `/api/v1/saved-jobs` | Đồng bộ OpenAPI và BFF |
| Trạng thái | Dùng `DRAFT`, `ACTIVE`, `PAUSED`, `CLOSED`, `EXPIRED`; map sang chuỗi lowercase ở event/gRPC | Nếu cần duyệt tin, giữ thêm `PENDING`/`REJECTED` nội bộ và thiết kế mapping rõ ràng |
| Duyệt tin | MVP đề xuất publish trực tiếp khi công ty đủ điều kiện | Nếu bắt buộc admin duyệt, bổ sung endpoint và thời gian trước giai đoạn CRUD |
| Company | Gọi Company Service để xác định company của recruiter và trạng thái xác minh | API hiện có `/api/v1/recruiter/company`; xác định cách truyền danh tính an toàn, timeout và lỗi |
| Lương | `salaryMin`, `salaryMax`, `salaryCurrency`, `isSalaryNegotiable`; số tiền dùng `Long`/`BigDecimal` | Chốt nullability khi thương lượng; min <= max nếu cùng có giá trị |
| Thời gian | `Instant`, PostgreSQL `TIMESTAMPTZ`, UTC; inject `Clock` cho logic hạn tuyển | FE hiển thị theo timezone người dùng |
| Danh mục | Giữ một category/tin theo model hiện tại; event xuất mảng một phần tử | Nếu FE cần nhiều category, chuyển quan hệ ngay trong migration đầu |
| Search | PostgreSQL và Specification cho MVP; sort allowlist, index theo query thực tế | Chỉ thêm Elasticsearch khi đo hiệu năng cho thấy cần |
| Xóa | Soft delete; ẩn khỏi public/search/saved jobs/gRPC nhận hồ sơ | Quy định riêng quyền recruiter xem tin đã xóa |
| Hạn mức | Chính sách cấu hình rõ ràng ở MVP; đồng bộ entitlement từ payment ở mốc B | Không tự gán quyền trả phí khi chưa có nguồn dữ liệu hợp lệ |

GET phải chỉ đọc theo quy tắc repo. Nếu cần đếm lượt xem, dùng một thao tác ghi riêng đã được bổ sung vào contract; không tăng `viewCount` trong GET chi tiết.

## 4. Lộ trình triển khai

Ước lượng cho một developer backend toàn thời gian: **15–22 ngày làm việc**, chưa gồm thời gian chờ thống nhất contract hoặc service phụ thuộc. Đây là ước lượng lập kế hoạch, không phải tiến độ đã cam kết.

### Giai đoạn 0 — Chốt contract và baseline (1 ngày)

- [ ] Chạy Maven wrapper với JDK 21, ghi nhận build/test baseline; xử lý khả năng resolve phiên bản trong `pom.xml` trước khi thêm thư viện. Không đổi version chỉ dựa vào suy đoán.
- [ ] Bổ sung/đồng bộ `contracts/openapi.yaml` ở root cho job/recruiter/saved jobs: fields, enum, query, pagination, lỗi và ví dụ request/response.
- [ ] Chốt các quyết định ở mục 3, đặc biệt duyệt tin, company ownership và quy tắc hạn mức.
- [ ] Đối chiếu `shared/proto/job_service.proto`, `shared/events/schemas/job-events.schema.json`, `shared/errors/error-codes.json`.

**Nghiệm thu:** build baseline có kết quả rõ ràng; có contract đủ để FE và BE triển khai cùng một cách; các bất đồng được ghi thành quyết định cụ thể.

### Giai đoạn 1 — Database và model (2 ngày)

- [ ] Thêm migration có version trong `src/main/resources/db/migration/`; cấu hình công cụ migration và tài khoản chạy migration.
- [ ] Thống nhất schema `jobs` cho toàn bộ entity; xác định tên bảng/cột rõ ràng.
- [ ] Hoàn thiện `JobPost`: salary range, location theo contract, experience level, audit timestamp, `createdBy`, `@Version`, mặc định counter = 0 và soft delete = false.
- [ ] Thêm `SavedJob` với UUID user/job và unique `(user_id, job_post_id)`; chỉ FK tới bảng job trong cùng DB.
- [ ] Thêm NOT NULL, FK, CHECK lương/headcount, unique tên hoặc mã skill/category theo chính sách chuẩn hóa.
- [ ] Rà soát `equals/hashCode` của bảng nối skill: tránh kéo quan hệ lazy/hai chiều vào so sánh; kiểm tra `@MapsId`, cascade và orphan removal.
- [ ] Seed category/skill để tạo tin được ngay; dùng upsert hoặc migration seed không gây trùng.
- [ ] Thêm index public status/deadline, company/status/createdAt và saved jobs theo user; kiểm chứng bằng query plan sau khi có dữ liệu.
- [ ] Tách cấu hình môi trường, bỏ credential cố định khỏi YAML; dùng schema validation khi khởi động thay cho tự sửa schema.

**Nghiệm thu:** DB mới dựng được từ đầu; DB đã có outbox nâng cấp được; lưu/sửa job kèm skills thành công; rollback transaction không để dữ liệu mồ côi.

### Giai đoạn 2 — Xác thực, DTO và lỗi (2 ngày)

- [ ] Thêm `security/`: xác minh JWT tương thích Auth Service, kiểm tra hạn token, role và permission `job_post:*`.
- [ ] Thêm `client/CompanyClient.java` và cấu hình timeout; lấy company thuộc recruiter qua danh tính đã xác thực. Không đọc trực tiếp DB company theo ADR-002.
- [ ] Viết `JobPostCreationRequest`, `JobPostUpdateRequest`, DTO đổi trạng thái, response list/detail và mapper.
- [ ] Validation: title không trống/tối đa 200 theo event contract; description và độ dài giới hạn; category/skills tồn tại, không trùng skill; headcount dương; salary hợp lệ; publish yêu cầu deadline tương lai và đủ trường bắt buộc.
- [ ] Tách validation bản nháp và publish để draft có thể chưa đủ nội dung theo contract đã chốt.
- [ ] Thêm `GlobalExceptionHandler`, lỗi có `error.code`, `message`, `timestamp`, `fieldErrors` đúng quy tắc FE; không trả stack trace cho client.
- [ ] Phân biệt token lỗi 401, thiếu quyền 403, không tìm thấy 404, conflict 409, dependency unavailable 503 theo contract.

**Nghiệm thu:** recruiter A không sửa/đọc màn quản lý của công ty B; không lấy `companyId` từ request để bỏ qua ownership; public API không lộ draft hoặc dữ liệu quản trị.

### Giai đoạn 3 — CRUD và vòng đời tin (3 ngày)

- [ ] Thêm `service/JobPostService.java`, `controller/RecruiterJobController.java` và query repository có điều kiện ownership/soft delete.
- [ ] Tạo draft, cập nhật nội dung và skills trong một transaction; trả DTO, không serialize trực tiếp entity JPA.
- [ ] Danh sách/chi tiết tin thuộc công ty recruiter, lọc status và phân trang.
- [ ] Publish, pause, resume, close và soft delete bằng các command rõ ràng; không cho client set status/counter/audit field tùy ý qua update DTO.
- [ ] Kiểm tra công ty đủ điều kiện khi publish/resume; thao tác sửa tin active cần validation tương đương publish.
- [ ] Thêm optimistic locking và cách báo stale update; kiểm tra deadline ngay khi đọc/quyết định nhận hồ sơ.
- [ ] Thêm scheduled expiration chạy theo batch; cập nhật có điều kiện để nhiều instance không chuyển trạng thái lặp.

**Vòng đời đề xuất:** `DRAFT → ACTIVE`; `ACTIVE → PAUSED/CLOSED/EXPIRED`; `PAUSED → ACTIVE/CLOSED/EXPIRED`. `CLOSED` và `EXPIRED` kết thúc vòng đời ở MVP; tạo bản nháp mới nếu muốn đăng lại. Xóa active phải làm mất hiệu lực nhận hồ sơ và có sự kiện tương ứng khi hoàn thiện outbox.

**Nghiệm thu:** transition sai bị chặn; tại `deadline <= now` tin không nhận hồ sơ dù scheduler chưa chạy; transaction lỗi không để job và skill lệch nhau.

### Giai đoạn 4 — Public search và saved jobs (2–3 ngày)

- [ ] Thêm `controller/JobPostController.java`, `SavedJobController.java`, `SavedJobService.java`, repository/specification.
- [ ] Public list/detail chỉ cho tin active, chưa hết hạn, chưa xóa; trường hợp công ty mất điều kiện hoạt động cần chính sách fail-safe hoặc dữ liệu projection có thời hạn rõ ràng.
- [ ] Bộ lọc theo contract: keyword, category, location, salary, experience level, job type, work mode và company; phân trang/sort có giới hạn và thứ tự ổn định.
- [ ] Quy định cách lọc salary range, tin thương lượng và keyword; bảo đảm không mất/trùng job khi join nhiều skills.
- [ ] Saved jobs gắn với user trong JWT; lưu lặp không tạo bản ghi trùng; bỏ lưu lặp cho kết quả ổn định; ẩn tin hết hiệu lực theo chính sách đã chốt.
- [ ] Kiểm tra N+1 và tránh gọi Company Service một lần cho mỗi item; dùng batch/cache/projection có chiến lược cập nhật rõ ràng.
- [ ] Đo search theo yêu cầu repo `< 200ms`; đề xuất tiêu chí đo p95 phía service với bộ seed 10.000 tin, page size 20, bộ lọc đại diện và môi trường được ghi lại.

**Nghiệm thu mốc A:** FE chạy luồng recruiter tạo/publish/sửa/đóng tin và candidate search/xem/lưu/bỏ lưu bằng API thật; không dùng dữ liệu giả để che lỗi tích hợp.

### Giai đoạn 5 — gRPC nội bộ (1–2 ngày)

- [ ] Generate code từ root `shared/proto/job_service.proto`, cấu hình server cổng `50054` theo service registry.
- [ ] Implement `GetJobStatus`: trả trạng thái đã mapping, company ID, expiresAt; `is_accepting` chỉ true khi active, còn hạn, chưa xóa và đủ điều kiện công ty.
- [ ] Implement `GetJobSnapshot`: title, company name, location, employment type, experience level, required skills, snapshotAt UTC.
- [ ] Không gọi DB company; lấy tên công ty qua client/projection và quy định xử lý khi nguồn này unavailable.
- [ ] Map UUID sai, không tìm thấy, dependency lỗi sang gRPC status; cấu hình timeout, kết nối nội bộ và xác thực service phù hợp môi trường.
- [ ] Kiểm thử contract với Application Service, bao gồm thời điểm đúng deadline và soft delete.

**Nghiệm thu:** Application Service dùng được cả hai RPC; API REST, gRPC và scheduler có cùng quy tắc xác định tin còn nhận hồ sơ.

### Giai đoạn 6 — Kafka, outbox và payment (2–3 ngày)

- [ ] Map `jobs.outbox` hiện có; ghi job và event trong cùng transaction.
- [ ] Phát `job.created`, `job.updated`, `job.closed` theo schema dùng chung lên `searchjob.job.events`, key theo job ID.
- [ ] Chốt ngữ nghĩa: tạo draft vẫn có thể phát `job.created` với status draft; consumer chỉ xử lý tin eligible; publish/pause/resume phát update, close/expire phát closed với reason phù hợp. Không phát cùng một transition nhiều lần do scheduler.
- [ ] Thêm envelope `event_id`, version, timestamp, source service, correlation ID; mapping snake_case của event độc lập với camelCase REST.
- [ ] Publisher chỉ đánh dấu published sau khi broker xác nhận; retry/backoff, claim batch an toàn khi nhiều instance, giữ event ID khi gửi lại và theo dõi outbox tồn đọng.
- [ ] Không khẳng định exactly-once: thiết kế consumer idempotent và xử lý thứ tự/version khi duplicate hoặc retry.
- [ ] Tạo topic dev với replication factor phù hợp một broker; không áp dụng máy móc giá trị 3 của registry vào Compose một node.
- [ ] Consume payment theo group `job-posting-consumer`; lưu processed event ID và entitlement company từ `payment.completed`; xử lý expiry và giới hạn publish đồng thời để không vượt quota.
- [ ] Chốt hành vi `payment.failed`, event đến trễ và package hết hạn; không thu hồi một quyền đã cấp hợp lệ chỉ vì giao dịch khác thất bại.
- [ ] Nghiệp vụ `company_inactive` chưa có company event schema/topic tương ứng trong phần đã khảo sát: thiết kế polling/revalidation tạm thời hoặc bổ sung contract riêng trước khi triển khai consumer.
- [ ] Chốt nguồn `applicationCount`: hợp đồng event ứng tuyển, chống tăng lặp và chính sách withdrawn; chưa có contract thống nhất thì chưa cập nhật counter theo suy đoán.

**Nghiệm thu:** Kafka tắt không làm mất mutation đã commit; broker phục hồi gửi lại được; duplicate payment không cộng quyền hai lần; event payload vượt qua kiểm tra schema.

### Giai đoạn 7 — Vận hành và bàn giao (2–3 ngày)

- [ ] Thêm Dockerfile, cấu hình local/test/deploy, endpoint `/health` và `/ready` theo registry; liveness không phụ thuộc DB, readiness phản ánh dependency bắt buộc.
- [ ] Log có correlation ID; theo dõi latency/lỗi HTTP và gRPC, scheduler, consumer lag, retry và tuổi event outbox cũ nhất.
- [ ] Viết `docs/api.md`, `docs/database-and-running.md`, README service; cung cấp OpenAPI và Postman collection khớp implementation.
- [ ] Test migration trên PostgreSQL thật bằng môi trường test tách biệt/Testcontainers; không chỉ dựa vào H2 cho schema và kiểu dữ liệu PostgreSQL.
- [ ] Chạy test nghiệp vụ/API/integration, package Docker và smoke test đầy đủ từ môi trường sạch; ghi lệnh chạy và kết quả vào báo cáo bàn giao.

**Nghiệm thu mốc B:** khởi động service theo tài liệu, qua health/readiness; REST/gRPC/event hoạt động; có bằng chứng test và các giới hạn còn lại được ghi rõ.

## 5. Danh sách API cần hoàn thiện

Các route đã có trong quy tắc repo phải được giữ đúng; route mở rộng dưới đây là **đề xuất**, cần đưa vào OpenAPI ở giai đoạn 0 trước khi triển khai.

| Method | Endpoint | Người dùng | Chức năng / nguồn |
| --- | --- | --- | --- |
| GET | `/api/v1/jobs` | Public | Tìm kiếm, lọc, phân trang; đã có trong quy tắc repo |
| GET | `/api/v1/jobs/{id}` | Public | Chi tiết tin công khai; đã có trong quy tắc repo |
| GET, POST | `/api/v1/recruiter/jobs` | Recruiter | Danh sách tin của công ty / tạo tin; đã có trong quy tắc repo |
| GET, PUT, DELETE | `/api/v1/recruiter/jobs/{id}` | Recruiter sở hữu tin | Xem quản trị / cập nhật / soft delete; đề xuất |
| POST | `/api/v1/recruiter/jobs/{id}/publish` | Recruiter sở hữu tin | Publish draft; đề xuất |
| POST | `/api/v1/recruiter/jobs/{id}/pause` | Recruiter sở hữu tin | Tạm dừng; đề xuất |
| POST | `/api/v1/recruiter/jobs/{id}/resume` | Recruiter sở hữu tin | Tiếp tục nhận hồ sơ; đề xuất |
| POST | `/api/v1/recruiter/jobs/{id}/close` | Recruiter sở hữu tin | Đóng tin, kèm reason; đề xuất |
| GET, POST, DELETE | `/api/v1/saved-jobs` | Candidate | Danh sách / lưu / bỏ lưu; path và method có trong quy tắc, body/query cần chốt |
| GET | `/api/v1/job-categories`, `/api/v1/skills` | Theo contract | Dữ liệu danh mục; đề xuất |
| GET | `/health`, `/ready` | Hạ tầng | Đúng service registry |

Không dùng API quản lý hồ sơ ứng tuyển của Application Service để thay thế các endpoint quản lý tin.

## 6. Bản đồ file sẽ sửa/tạo

Package gốc: `src/main/java/com/searchjob/jobpostingservice/`.

| Vị trí | Việc thực hiện |
| --- | --- |
| `pom.xml` | Migration, security/JWT, gRPC, Kafka, health/metrics và dependency test tương ứng |
| `src/main/resources/application.yaml` | Biến môi trường, JPA, migration, JWT, client, gRPC, Kafka |
| `src/main/resources/db/migration/` | Bảng nghiệp vụ, constraint, index, seed và tiếp nhận outbox |
| `entity/` | Sửa model hiện có; thêm SavedJob, outbox, entitlement/dedup khi đến giai đoạn tích hợp |
| `repository/` | Query public/ownership, Specification, saved job, expiration batch và outbox |
| `dto/request/`, `dto/response/`, `mapper/` | Contract request/response và mapping |
| `service/` | CRUD, lifecycle, search, saved jobs và policy |
| `controller/` | Public, recruiter, saved jobs, danh mục và health |
| `security/`, `exception/` | JWT, phân quyền và lỗi chuẩn |
| `client/`, `config/` | Company client, timeout, Clock và cấu hình tích hợp |
| `grpc/`, `event/`, `scheduler/` | RPC server, publisher/consumer và expiration |
| `src/test/java/`, `src/test/resources/` | Test nghiệp vụ, repository, API và cấu hình test độc lập |
| `Dockerfile`, `README.md`, `docs/` | Chạy local/deploy, API và báo cáo kiểm thử |
| Root `contracts/openapi.yaml`, `shared/` | Đồng bộ hợp đồng; mọi thay đổi cần xét tương thích consumer |

## 7. Bộ kiểm thử bắt buộc trước bàn giao

- [ ] Tạo draft/publish thành công; category/skill sai hoặc trùng; title trống; lương âm/min > max; deadline quá hạn.
- [ ] Chưa đăng nhập, token giả/hết hạn, candidate gọi API recruiter, recruiter khác công ty truy cập tin.
- [ ] Update skill xóa được liên kết cũ; transaction thất bại rollback cả job và outbox; stale update trả conflict.
- [ ] Search và detail không lộ draft/paused/closed/expired/deleted; GET không ghi DB; phân trang không trùng do join skill.
- [ ] Lưu job đồng thời không tạo trùng; user không truy cập saved jobs của người khác; xử lý tin bị xóa/hết hạn.
- [ ] Biên `deadline == now`, scheduler chạy lặp và nhiều instance; REST/gRPC thống nhất trạng thái.
- [ ] Company timeout/unverified, publish song song sát quota, entitlement hết hạn và duplicate payment.
- [ ] Kafka unavailable/recovery, publisher gửi lại sau crash, event sai schema, thứ tự event và dedup consumer.
- [ ] Migration trên DB sạch và DB có outbox; không truy cập database service khác.
- [ ] FE đi hết luồng thật; đo search và smoke test Docker theo cấu hình được ghi lại.

## 8. Thứ tự bắt đầu và điều kiện hoàn thành

Thứ tự phụ thuộc: **contract → schema/model → security/DTO → CRUD/lifecycle → search/saved jobs → gRPC → outbox/payment → vận hành/bàn giao**. Viết test thiết yếu cùng từng giai đoạn; giai đoạn cuối tập trung chạy tích hợp và nghiệm thu.

Ba việc nên làm ngay ở phiên code tiếp theo:

1. Chốt OpenAPI, status mapping và chính sách duyệt tin.
2. Sửa schema về `jobs`, chuẩn hóa model và tạo migration có thể chạy được.
3. Hoàn thiện `JobPostCreationRequest`, ownership check và luồng tạo draft đầu tiên kèm test transaction/phân quyền.

Service chỉ được đánh dấu hoàn thành toàn bộ khi cả hai mốc A/B đạt tiêu chí, kiểm thử có kết quả thực tế, tài liệu chạy lại được và các tích hợp không còn phụ thuộc mock. Nếu mới đạt mốc A, ghi rõ “MVP hoàn thành, tích hợp hệ thống còn lại” trong báo cáo.

/// Các quyết định chốt:
chốt puplish tin trực tiếp
chốt thêm tính năng thương lượng
thêm tính năng soft delete
// thêm bảng saved job

## 9. Cập nhật triển khai ngày 30 tháng 10 năm 2026

Đã triển khai các phần nền tảng và luồng tạo draft đầu tiên. Không đánh dấu toàn bộ giai đoạn 0–3 hoặc mốc A/B hoàn thành.

| Giai đoạn | Kết quả đợt này | Báo cáo riêng |
| --- | --- | --- |
| 0 | Build JDK 21, contract cho API tạo draft tại root `contracts/openapi.yaml`; các API khác và tích hợp FE chưa hoàn thành | `docs/reports/00_baseline_va_hop_dong_api.docx` |
| 1 | Entity, SavedJob, migration V1/V2, seed, constraint, index, cấu hình môi trường; chưa đo query plan | `docs/reports/01_database_va_entity.docx` |
| 2 | JWT, role/permission, Company Client, DTO tạo draft và lỗi; DTO cập nhật/publish còn lại | `docs/reports/02_xac_thuc_dto_va_loi.docx` |
| 3 | POST tạo draft và transaction job/skills; CRUD còn lại, publish và scheduler chưa triển khai | `docs/reports/03_tao_draft_va_kiem_thu.docx` |

Bằng chứng kiểm tra: 12 test chính đạt trên PostgreSQL 17.6 tại database `jobs_test` có outbox; thêm 1 test context đạt tại `jobs_clean` với schema sạch; executable JAR đóng gói thành công. Log nằm trong `target/test-run.log`, `target/clean-migration.log`, `target/package.log`.

Company Service trong test dùng HTTP stub. Chưa nghiệm thu FE hoặc tích hợp liên service thật. Các DOCX đã kiểm tra cấu trúc OOXML và nội dung; kiểm tra bố cục bằng renderer đang thiếu `soffice.exe` trong môi trường Windows.

Công việc tiếp theo: hợp đồng và API danh sách/chi tiết/cập nhật/soft delete của recruiter, publish trực tiếp và vòng đời tin, sau đó public search và saved job API. Giữ nguyên các quyết định bạn đã chốt ở trên.

## 10. Cập nhật REST API ngày 31 tháng 10 năm 2026

Theo yêu cầu mới, tạm hoãn payment và quota. Đã hoàn thiện phần REST API còn lại; không dùng kết quả này để coi FE, gRPC, Kafka/outbox hoặc toàn service đã nghiệm thu. Các mục hiện trạng và cập nhật ngày 30/10 ở trên là lịch sử khảo sát, không phải tiến độ mới nhất.

| Phần | Kết quả hiện tại | Việc chưa nghiệm thu |
| --- | --- | --- |
| Contract REST | OpenAPI 0.2.0 có đủ 18 thao tác, bản root và service đồng bộ; parse YAML và local refs đạt | Đối chiếu FE/BFF chạy thật; hợp đồng triển khai gRPC/event |
| Database | Migration V3 bổ sung audit đóng tin và projection company visibility; nâng cấp DB cũ V2 và dựng schema sạch đều đạt | Query plan và benchmark dữ liệu lớn |
| Security và DTO | Quyền theo action Auth đã seed, DTO cập nhật/command, lỗi query/body/version | Kiểm thử Auth và Company thật |
| Recruiter | CRUD, ownership, soft delete, optimistic version, publish/pause/resume/close, effective expiration và batch worker | Kafka lifecycle events, FE integration |
| Public và saved jobs | Search/lọc/phân trang, detail, category/skill, saved list/save/unsave; visibility TTL fail closed | SLA p95 200 ms trên 10000 tin và FE integration |
| Bàn giao REST | Health/readiness, README, API docs, lựa chọn/trade-off, test PostgreSQL và JAR | Docker release, telemetry, gRPC, Kafka/outbox |
| Payment | Tạm bỏ, publish không kiểm tra quota hoặc entitlement | Chỉ triển khai lại khi được yêu cầu |

Bộ test hiện tại: **27/27 đạt**, thêm **1/1 test context trên database sạch**; không failure/error/skip. Kiểm tra số query cho trang được đo: public list tối đa 2, recruiter list tối đa 3. JAR đóng gói thành công. Log ở `target/rest-api-test.log`, `target/rest-clean-migration.log`, `target/rest-package.log`; báo cáo chi tiết ở `docs/verification-report.md`.

Lựa chọn và trade-off được ghi trong `docs/design-decisions.md`, cách gọi API ở `docs/api.md`. Báo cáo DOCX mới theo phần giai đoạn 3, 4 và bàn giao REST ở `docs/reports/`, ngày 31/10/2026. Các DOCX đã kiểm tra cấu trúc/nội dung nhưng vẫn thiếu kiểm tra trực quan do môi trường không có `soffice.exe`.

Phần cần làm sau đợt REST: chạy luồng FE cùng Auth/Company thật, đo search, rồi triển khai gRPC, Kafka/outbox và vận hành theo phạm vi được chọn. Payment giữ trạng thái hoãn theo yêu cầu người dùng.
