# Database và hướng dẫn chạy

## PostgreSQL trong Docker

Từ thư mục gốc repository:

```powershell
docker compose -f docker-compose.infra.yml up -d postgres
docker compose -f docker-compose.infra.yml ps postgres
```

Docker Desktop phải đang chạy Linux Engine.

| Cấu hình | Giá trị mặc định |
| --- | --- |
| Container | searchjob-postgres |
| Host từ máy phát triển | localhost |
| Port từ máy phát triển | 15432 |
| Port trong mạng Docker | 5432 |
| Database | searchjob_company |
| Schema | company |
| Runtime user | svc_company |
| Runtime password | Giá trị đã cấu hình khi tạo user; script dev dùng <CHANGE_ME> |
| Admin | postgres |

Volume postgres_data chứa dữ liệu của tất cả database trong PostgreSQL, gồm auth và company. Không xóa volume để áp dụng thay đổi company.

## Khởi tạo hoặc nâng cấp schema

Khi volume mới, Docker tự chạy infrastructure/scripts/db-init/01_init_postgres.sql. Phần Company Service đã có các bảng và index cần thiết, kể cả version và user_id duy nhất.

Khi volume đã tồn tại, script init không tự chạy lại. Kết nối bằng postgres vào database searchjob_company và chạy toàn bộ [sql/01_company_schema.sql](sql/01_company_schema.sql). Script có transaction và chỉ thay đổi schema company, đồng thời cấp quyền CONNECT cho user của company service.

Có thể thực thi từ thư mục gốc repository:

```powershell
Get-Content -Raw -Encoding UTF8 .\services\company-service\docs\sql\01_company_schema.sql | docker exec -i searchjob-postgres psql -U postgres -d searchjob_company -v ON_ERROR_STOP=1
```

Script tạo bảng chưa có, thêm version nếu thiếu và thêm unique index trên user_id. Không xóa bảng hay dữ liệu. Các bảng đã tồn tại giữ nguyên cấu trúc ngoài các ALTER/CREATE INDEX được ghi rõ trong script; đây không phải công cụ tự động sửa mọi schema cũ.

Nếu dữ liệu hiện có nhiều hồ sơ cùng user_id, unique index sẽ báo lỗi và transaction rollback. Cần xử lý bản ghi trùng theo nghiệp vụ trước khi chạy lại; script không tự xóa dữ liệu.

Migration chạy thủ công bằng admin. Ứng dụng dùng ddl-auto=validate và tài khoản runtime chỉ có quyền thao tác dữ liệu; chưa tích hợp Flyway tự chạy lúc khởi động.

Để có dữ liệu dropdown mẫu, chạy tiếp [sql/02_reference_data.sql](sql/02_reference_data.sql), cũng bằng admin trong searchjob_company:

```powershell
Get-Content -Raw -Encoding UTF8 .\services\company-service\docs\sql\02_reference_data.sql | docker exec -i searchjob-postgres psql -U postgres -d searchjob_company -v ON_ERROR_STOP=1
```

Seed là dữ liệu phát triển tùy chọn, không phải danh mục hành chính/ngành nghề đầy đủ. Các GET danh mục trả mảng rỗng nếu chưa nhập hoặc seed dữ liệu.

## Cấu hình ứng dụng

Cấu hình ở src/main/resources/application.yaml:

| Biến môi trường | Mặc định |
| --- | --- |
| COMPANY_SERVICE_PORT | 3003 |
| COMPANY_DB_HOST | localhost |
| COMPANY_DB_PORT | 15432 |
| COMPANY_DB_NAME | searchjob_company |
| COMPANY_DB_SCHEMA | company |
| COMPANY_DB_USER | svc_company |
| COMPANY_DB_PASSWORD | <CHANGE_ME> |
| JWT_SECRET | Khóa dev giống auth-service |

JWT_SECRET phải giống auth-service. Khi triển khai thực tế, đặt khóa riêng qua biến môi trường cho cả hai dịch vụ.

Spring Boot hiện không tự nạp .env; hãy đặt biến trong terminal hoặc cấu hình Run của IDE. .env.example ở gốc có COMPANY_DB_PORT=5432; nếu dùng giá trị đó khi chạy Java trực tiếp trên máy, cần đổi biến môi trường thành 15432. Khi chạy trong cùng mạng Docker, dùng host postgres và port 5432.

Ví dụ PowerShell:

```powershell
$env:COMPANY_DB_HOST = "localhost"
$env:COMPANY_DB_PORT = "15432"
$env:COMPANY_DB_NAME = "searchjob_company"
$env:COMPANY_DB_SCHEMA = "company"
$env:COMPANY_DB_USER = "svc_company"
$env:COMPANY_DB_PASSWORD = "<mat-khau-da-dat>"
```

## Chạy và kiểm thử

Cần JDK 21 và Maven. Kiểm tra JAVA_HOME để tránh Maven dùng JDK 17 dù java -version đang trả 21.

Từ thư mục services/company-service:

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

Hoặc dùng Maven cài sẵn:

```powershell
mvn test
mvn spring-boot:run
```

Test sử dụng H2 riêng trong bộ nhớ, chế độ PostgreSQL, schema company và create-drop. Không trỏ test vào database phát triển thật.

Sau khi chạy:

```powershell
Invoke-RestMethod http://localhost:3003/health
Invoke-RestMethod http://localhost:3003/ready
```

Đăng nhập auth-service bằng tài khoản recruiter để lấy access token. Gửi token trong Authorization cho API recruiter; dùng tài khoản admin cho API duyệt.

## Các lỗi đã gặp

- Docker named pipe không tồn tại: mở Docker Desktop, chờ Engine running rồi thử lại.
- CONNECT privilege: kiểm tra đúng user svc_company; admin cấp GRANT CONNECT ON DATABASE searchjob_company TO svc_company.
- Missing table company.companies: chạy SQL schema bằng admin trong đúng database. ddl-auto=validate không tạo bảng.
- Relation company.locations không tồn tại: chạy toàn bộ script, tạo danh mục trước companies và index. Trong IDE cần chọn toàn bộ script thay vì chỉ thực thi câu tại con trỏ.
- Missing column version: chạy lại sql/01_company_schema.sql.
- Lỗi release version 21 not supported: đặt JAVA_HOME tới JDK 21 rồi mở lại terminal/Run configuration.
