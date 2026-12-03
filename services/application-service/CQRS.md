# Application-service: CQRS với PostgreSQL, Debezium, Kafka và Elasticsearch

## Luồng dữ liệu

```text
POST/PATCH → command interactor → JobApplication → PostgreSQL
                                               ├── applications
                                               ├── status_history
                                               └── outbox → publisher hiện có → business-event topic

PostgreSQL WAL → Debezium/Kafka Connect → 2 CDC topics → projection consumer → Elasticsearch
GET / gRPC → query interactor → ApplicationQueries → Elasticsearch
```

`ApplicationCommandStore` chỉ phục vụ command, kể cả đọc aggregate để kiểm tra nghiệp vụ. `ApplicationQueries` trả read model, không tải JPA entity hoặc domain aggregate. Cả sáu use case đọc đều dùng Elasticsearch: danh sách candidate, danh sách recruiter, chi tiết, lịch sử, tham chiếu tải CV và gRPC matching. Quyền sở hữu company vẫn được kiểm tra qua Company/Profile gateway. URL tải CV được ký lúc truy cập; private object key không có trong response công khai.

Command giữ nguyên transaction application/history/outbox, `@Version`, chống nộp trùng và cleanup CV khi rollback. Không có dual write từ command sang Elasticsearch. CDC đọc trực tiếp `application.applications` và `application.status_history`, độc lập với business event đang có.

## Khởi động để trải nghiệm trên Windows / PowerShell

Chạy các lệnh từ **repository root**, với Docker Desktop dùng Linux containers và Python 3.10+. Hạ tầng có thêm Kafka Connect, nên cần cấp đủ RAM cho Docker (khuyến nghị ít nhất 8 GB nếu chạy toàn bộ backend).

### 1. Cấu hình `.env`

Nếu chưa có file thì sao chép `.env.example` thành `.env`. Giữ cấu hình upstream và credential thật đang dùng của hệ thống. Điền các password còn trống bằng giá trị ngẫu nhiên, bao gồm `APP_CDC_DB_PASSWORD` mới. Mật khẩu này dùng cho role replication riêng, khác với `APP_DB_PASSWORD` và `POSTGRES_ADMIN_PASSWORD`.

Để submit thật qua API, cần cấu hình Cloudinary cùng profile-service, JWT secret chung, Job gRPC service token, `PROFILE_GRPC_SERVICE_TOKEN` dùng chung giữa Application/Profile và các upstream sẵn sàng. Profile cung cấp snapshot nộp đơn qua một gRPC call trên cổng 50052; xem README của hai service để cấu hình TLS hoặc plaintext khi chạy local. Các biến bắt buộc của dịch vụ khác trong Compose vẫn cần giá trị hợp lệ; riêng bộ test ở phần cuối không cần credential Cloudinary/AI thật.

Các giá trị mặc định cho CDC local:

```dotenv
GATEWAY_PORT=8000
APP_CDC_DB_HOST=postgres
APP_CDC_DB_PORT=5432
APP_CDC_DB_NAME=searchjob_applications
APP_CDC_DB_SSLMODE=disable
APP_CDC_DB_PASSWORD=<mật-khẩu-replication-riêng>
APP_ELASTICSEARCH_INDEX=searchjob_applications_v1
APP_ELASTICSEARCH_HISTORY_INDEX=searchjob_application_history_v1
APP_CDC_CONSUMER_GROUP=application-projection-v1
JOBS_GRPC_ALLOW_PLAINTEXT=true
```

Compose hiện tại của các upstream lấy JDBC URL từ `.env`. Nếu muốn auth/company/job cũng dùng PostgreSQL local, đặt thêm:

```dotenv
AUTH_DB_URL=jdbc:postgresql://postgres:5432/searchjob_auth?currentSchema=auth
COMPANY_DB_URL=jdbc:postgresql://postgres:5432/searchjob_company?currentSchema=company
JOBS_DB_URL=jdbc:postgresql://postgres:5432/searchjob_jobs?currentSchema=jobs
```

Giữ cấu hình payment/subscription/AI đã có khi khởi động toàn bộ stack. Bộ CQRS dùng Kafka 3.9.1 đã kiểm thử; nếu volume Kafka hiện có được tạo bằng phiên bản mới hơn, giữ phiên bản tương thích với volume đó, không hạ phiên bản broker trên dữ liệu cũ.

### 2. Khởi động hạ tầng và application-service

Overlay bên dưới ép **cả application-service và Debezium cùng dùng PostgreSQL local**; các upstream khác tiếp tục theo `.env` hiện tại. Dùng cùng tên Compose project bạn đang dùng cho stack để tái sử dụng đúng volumes. Không cần xóa volume hay reset database.

```powershell
$stack = @(
  '-f', 'docker-compose.infra.yml',
  '-f', 'docker-compose.yml',
  '-f', 'docker-compose.application-cqrs-local.yml',
  '--profile', 'cqrs'
)
docker compose @stack up -d --wait --wait-timeout 240 postgres kafka elasticsearch debezium
docker compose @stack up -d --build application-service
docker compose @stack logs --tail 80 application-service
```

PostgreSQL được khởi động với `wal_level=logical`. Nếu container cũ đã chạy trước thay đổi cấu hình, lệnh `up` sẽ recreate container và giữ volume. Flyway của application-service áp dụng V2 để đặt `REPLICA IDENTITY FULL`, bảo đảm snapshot JSONB lớn không mất khi chỉ cập nhật status.

Đợi application-service khởi động xong và migration V2 thành công. `/health` kiểm tra tiến trình; `/ready` kiểm tra PostgreSQL, Cloudinary và hai index Elasticsearch, **không xác nhận CDC đã bắt kịp**.

### 3. Tạo role/publication và đăng ký Debezium

```powershell
docker compose @stack run --rm --no-deps application-cdc-init
python infrastructure/debezium/register-application-cdc.py
Invoke-RestMethod http://localhost:18083/connectors/application-postgres-cdc/status
```

Lệnh init dùng PostgreSQL admin để tạo/cập nhật role `svc_application_cdc`, cấp SELECT cho đúng hai bảng và tạo publication `application_cqrs`. Có thể chạy lại trên volume cũ. Connector dùng role replication này, không dùng tài khoản admin.

Kết quả cần có connector **RUNNING** và task **RUNNING**. Lần đăng ký đầu, Debezium snapshot các hồ sơ/lịch sử đã có rồi tiếp tục stream WAL. Topic mặc định:

- `application-cdc.application.applications`
- `application-cdc.application.status_history`

Connector JSON chỉ lưu placeholder; Kafka Connect giải quyết credential từ biến môi trường. Khi đổi password replication, chạy lại init, recreate Debezium để nạp biến mới rồi đăng ký lại connector.

### 4. Khởi động hệ thống và mở Swagger

```powershell
docker compose @stack up -d --build
docker compose @stack ps
```

Mở `http://localhost:8000/docs/` theo cấu hình gateway của dự án, hoặc Swagger trực tiếp của application-service tại `http://localhost:3005/swagger-ui/index.html`. Nếu gateway dùng đường dẫn tài liệu khác, xem `gateway/src/routes/documentation.js`. Đăng nhập bằng tài khoản candidate/recruiter hiện có.

### 5. Thử một vòng submit → đọc → cập nhật → lịch sử

Chuẩn bị một job đang nhận hồ sơ, một CV thuộc candidate, candidate access token và recruiter access token của company sở hữu job. Có thể thao tác qua frontend/Swagger hoặc PowerShell:

```powershell
$baseUrl = 'http://localhost:8000'
$candidateHeaders = @{ Authorization = 'Bearer <candidate-access-token>' }
$recruiterHeaders = @{ Authorization = 'Bearer <recruiter-access-token>' }
$body = @{ jobId = '<job-uuid>'; resumeId = '<resume-uuid>'; coverLetter = 'CQRS demo' } | ConvertTo-Json
$submitted = Invoke-RestMethod -Method Post -Uri "$baseUrl/api/v1/applications" `
  -Headers $candidateHeaders -ContentType 'application/json' -Body $body
$applicationId = $submitted.data.id

# Có thể phải gọi lại sau một lúc để CDC + Elasticsearch refresh bắt kịp.
Invoke-RestMethod "$baseUrl/api/v1/applications" -Headers $candidateHeaders
Invoke-RestMethod "$baseUrl/api/v1/applications/$applicationId" -Headers $candidateHeaders

$update = @{ status = 'reviewing'; version = $submitted.data.version; note = 'CQRS demo' } | ConvertTo-Json
Invoke-RestMethod -Method Patch -Uri "$baseUrl/api/v1/applications/$applicationId/status" `
  -Headers $recruiterHeaders -ContentType 'application/json' -Body $update
Invoke-RestMethod "$baseUrl/api/v1/applications/$applicationId/history" -Headers $candidateHeaders
```

Response command có dữ liệu mới nhất ngay sau PostgreSQL commit. GET có eventual consistency: lúc mới submit, chi tiết có thể chưa thấy hồ sơ; danh sách/lịch sử có thể chưa cập nhật. Frontend nên giữ response command để cập nhật giao diện. gRPC matching trả `UNAVAILABLE` khi projection chưa có để retry policy hiện tại của matching-service xử lý.

Xem document nội bộ local để xác nhận dữ liệu nằm trong Elasticsearch:

```powershell
Invoke-RestMethod "http://localhost:9200/searchjob_applications_v1/_doc/$applicationId"
docker compose @stack logs --tail 80 application-service debezium
```

### 6. Thử gián đoạn đồng bộ

```powershell
docker compose @stack stop debezium
# Thực hiện một command hợp lệ qua API: PostgreSQL vẫn commit, GET có thể giữ trạng thái cũ.
docker compose @stack start debezium
```

Sau khi connector và task RUNNING trở lại, dữ liệu sẽ bắt kịp từ WAL/offset đã lưu. Kiểm tra version/status ở PostgreSQL, GET API và Elasticsearch. Consumer chỉ commit offset sau khi index thành công. Khi index lỗi hoặc gặp sự kiện không hợp lệ, partition sẽ retry thay vì âm thầm bỏ qua dữ liệu.

## Dùng PostgreSQL cloud

Bỏ overlay `docker-compose.application-cqrs-local.yml`. Cấu hình `APP_DB_URL` và `APP_CDC_DB_HOST/PORT/NAME/SSLMODE` trỏ đúng **cùng một database**. CDC cần kết nối trực tiếp có logical replication, không dùng transaction-pooling endpoint. Nhà cung cấp phải hỗ trợ replication slot/publication và quyền replication.

Script init local dùng admin container; với cloud, quản trị viên chạy các SQL tương đương trong `infrastructure/debezium/prepare-application-cdc.sh` bằng tài khoản có quyền phù hợp. Không cấp quyền admin cho connector. Chỉ đăng ký connector sau khi Flyway và publication đã sẵn sàng.

## Kiểm thử tự động, không dùng dữ liệu thật

```powershell
powershell -ExecutionPolicy Bypass -File tests/cqrs/run-tests.ps1
```

Script khởi động project riêng `talentai-application-cqrs-qa`, không publish port và không đụng database phát triển. Maven/JDK 21 chạy trong Docker; chỉ cần Docker Desktop. Password cố định trong QA chỉ dành cho network kiểm thử riêng. Cloudinary/Profile/Job được giả lập tại biên; PostgreSQL, Debezium, Kafka và Elasticsearch đều chạy thật.

Bộ test kiểm tra contract REST/gRPC, tenant isolation, optimistic locking, rollback application/history/outbox/CV, snapshot dữ liệu cũ, JSONB/TOAST lớn, consumer dừng rồi chạy lại, chống replay cũ, CDC delete, rollback không lọt vào projection, phân trang quá 10.000 kết quả và tổng số chính xác. Kết quả ở `services/application-service/target/surefire-reports/`. Dùng `-KeepInfrastructure` để giữ container khi cần điều tra.

Kết quả xác minh ngày 2026-11-28: **69 tests passed, 0 failures, 0 errors, 0 skipped**, gồm 29 REST/pipeline integration tests. Ca lỗi ghi Elasticsearch kiểm tra command vẫn commit và consumer retry thành công; các dịch vụ ngoài CQRS được giả lập như mô tả ở trên.

Để chỉ chạy unit/architecture/transport tests với JDK 21 và Maven:

```powershell
cd services/application-service
.\mvnw.cmd '-Dtest=!ApplicationApiIntegrationTests' test
```

Test phân trang Elasticsearch tự bỏ qua nếu không có `APP_TEST_ELASTICSEARCH_URL`. Không đặt biến `APP_TEST_DB_*` trỏ database thật: integration suite cố ý reset dữ liệu trong database tên `application_qa*`.

## Vận hành và khôi phục

- Theo dõi connector/task state, Kafka consumer lag, lỗi projection, dung lượng WAL và `pg_replication_slots`. Connector chết lâu có thể giữ WAL làm đầy disk. `/ready` không thay thế theo dõi lag.
- WAL LSN được dùng làm external version của document; `version` trong response vẫn là version nghiệp vụ của PostgreSQL. Replay trùng/cũ bị từ chối. Dấu xóa bền vững trong index ngăn bản ghi đã xóa xuất hiện lại khi replay.
- Mapping tường minh; snapshot được giữ nguyên trong `_source` và không sinh hàng nghìn field động. Các trường `jobTitle`/`applicantName` đã được index dạng text, nhưng đợt này giữ nguyên API filter hiện tại.
- Khi gặp poison event: sửa nguyên nhân mapping/config/data rồi khởi động lại consumer; nó sẽ retry offset chưa commit. Không tự tăng offset để bỏ lỗi nếu chưa có kế hoạch sửa projection.
- Để rebuild toàn bộ sau khi mất index hoặc đổi mapping, dùng một connector mới với `topic.prefix`, `slot.name`, `publication.name` phù hợp và initial snapshot; đặt index/group/topic mới cho application-service. Cho consumer mới chạy từ đầu, đối chiếu dữ liệu trước khi chuyển query traffic. Một publication có thể tái dùng, nhưng mỗi connector phải có slot riêng. Không giả định Kafka còn lưu toàn bộ lịch sử vô hạn.
- Nếu PostgreSQL được restore sang timeline/nguồn mới, rebuild projection mới; không tái dùng external LSN của nguồn cũ như thể luôn tăng đơn điệu.
- Trong local, Elasticsearch/Kafka chưa bật authentication; không expose các cổng này ra Internet. Kafka Connect REST chỉ bind loopback. CDC chứa snapshot cá nhân; giới hạn quyền truy cập và retention ở môi trường dùng chung.

Ví dụ rebuild local trong **maintenance window**: đặt các biến sau trong `.env`, recreate application-service, rồi đăng ký connector mới. Query sẽ trỏ index mới ngay khi service được recreate, nên chỉ mở lại traffic sau khi đối chiếu hoàn tất:

```dotenv
APP_ELASTICSEARCH_INDEX=searchjob_applications_v2
APP_ELASTICSEARCH_HISTORY_INDEX=searchjob_application_history_v2
APP_CDC_CONSUMER_GROUP=application-projection-v2
APP_CDC_APPLICATIONS_TOPIC=application-cdc-v2.application.applications
APP_CDC_HISTORY_TOPIC=application-cdc-v2.application.status_history
```

```powershell
docker compose @stack up -d application-service
python infrastructure/debezium/register-application-cdc.py --name application-postgres-cdc-v2 `
  --topic-prefix application-cdc-v2 --slot-name application_cqrs_v2
```

Connector mới tái dùng publication `application_cqrs`, dùng slot riêng và snapshot toàn bộ hai bảng. Giữ index/connector cũ cho đến khi xác minh xong; sau đó quản trị viên có thể dọn connector và replication slot cũ. Không chỉ xóa index rồi mong consumer hiện tại tự phát lại các offset đã commit.

## Giới hạn nhất quán

Application và history là hai projection độc lập, nên có thể thấy application mới trước khi lịch sử mới xuất hiện. Đây không phải transaction đa document trên Elasticsearch. Query lỗi kết nối, timeout hoặc shard failure trả lỗi dependency thay vì giả thành danh sách rỗng. Phân trang sâu giữ nguyên contract `page/size` bằng PIT + `search_after`; trang rất sâu vẫn tốn nhiều lượt đọc, nên có thể bổ sung cursor API riêng khi có nhu cầu thực tế.
