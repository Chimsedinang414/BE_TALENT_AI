# Báo cáo hoàn thiện Company Service

Ngày thực hiện: 28/10/2026.

## Trạng thái ban đầu và kết quả

Ban đầu service có entity, cấu hình kết nối và lớp ApiResponse; chưa có controller/service/repository nghiệp vụ. Đã hoàn thiện các luồng hồ sơ công ty và xác minh có thể chạy độc lập với PostgreSQL, xác thực bằng access token của auth-service.

## Công việc đã làm

### Entity và dữ liệu

- Hoàn thiện Company, Industry, Location và VerificationStatus.
- Dùng UUID cho công ty; identity BIGINT cho danh mục.
- Đổi tên Industries/Locations thành Industry/Location.
- Bỏ categoryId; dùng liên kết industry và location qua khóa ngoại.
- Dùng ManyToOne LAZY, không cascade ghi/xóa từ hồ sơ sang danh mục.
- userId là UUID tham chiếu logic sang auth-service, không liên kết JPA xuyên database.
- Bỏ unique ở tên công ty, logo và website; giữ unique mã số thuế.
- Đặt trạng thái ban đầu UNVERIFIED, lưu enum dạng chuỗi.
- Lưu mô tả dạng TEXT, quy định chiều dài các trường và validation cơ bản.
- Tự quản lý createdAt/updatedAt bằng Instant và Hibernate timestamp.
- Thêm version với optimistic locking để phát hiện ghi đồng thời.
- Thêm unique index user_id: một recruiter có tối đa một hồ sơ công ty.
- Dùng entity graph cho truy vấn hồ sơ và danh sách để tải danh mục cùng truy vấn; DTO được tạo trong transaction.
- Tắt Open Session in View.

### Tầng nghiệp vụ và API

- Thêm CompanyRepository, IndustryRepository và LocationRepository.
- Thêm request/response DTO, không trả entity JPA trực tiếp.
- Thêm CompanyService với transaction cho các thao tác ghi.
- GET/PUT hồ sơ recruiter luôn lấy chủ sở hữu từ JWT.
- PUT tạo lần đầu, cập nhật cùng hồ sơ ở lần sau; kiểm tra mã số thuế trùng và danh mục tồn tại.
- Chuẩn hóa chuỗi, xóa trường tùy chọn khi PUT truyền null/bỏ trường, kiểm tra URL và năm thành lập.
- Công khai chi tiết công ty, danh mục ngành nghề và địa điểm.
- Gửi xác minh UNVERIFIED/REJECTED sang PENDING.
- Admin duyệt PENDING sang VERIFIED hoặc REJECTED.
- Khi đổi tên pháp lý hoặc mã số thuế, hồ sơ trở về UNVERIFIED.
- Danh sách admin có lọc trạng thái, phân trang và giới hạn size tối đa 100.
- Thêm /health và /ready; readiness kiểm tra kết nối database và trả 503 nếu lỗi.

### Xác thực và xử lý lỗi

- Thêm Spring Security và JJWT 0.12.5.
- Dùng cùng cách suy ra khóa ký JWT như auth-service hiện tại.
- Kiểm tra chữ ký, expiration, subject UUID và mảng roles.
- Từ chối token thiếu subject, hết hạn, sai chữ ký và refresh token không có roles.
- Recruiter quản lý hồ sơ của mình; admin mới được duyệt và xem danh sách quản trị.
- Dùng security stateless, tắt CSRF cho API Bearer token.
- Thêm lỗi JSON thống nhất cho validation, dữ liệu không tồn tại, xung đột dữ liệu, cập nhật đồng thời, xác thực và phân quyền.
- Không trả stack trace hoặc thông tin SQL nội bộ cho client.

### Database và vận hành

- Cấu hình đúng searchjob_company, schema company, user svc_company, cổng host 15432 và cổng service 3003.
- Giữ ddl-auto=validate; ứng dụng runtime không tự tạo bảng.
- Cập nhật riêng phần Company Service trong script init chung, bổ sung bảng và ràng buộc.
- Thêm docs/sql/01_company_schema.sql cho volume đã tồn tại: tạo bảng thiếu, thêm version, unique user_id và quyền runtime.
- Thêm docs/sql/02_reference_data.sql cho dữ liệu danh mục mẫu; chạy lặp không tạo bản ghi mẫu trùng.
- Giữ comment SQL cũ trong Company.java theo yêu cầu trước đó, thêm chú thích trỏ đến script nâng cấp hiện hành.
- Không áp dụng script vào database phát triển của người dùng trong lượt hoàn thiện này.

### Tài liệu

- docs/README.md: chức năng, cấu trúc tài liệu và phạm vi tích hợp.
- docs/api.md: endpoint, request/response, quyền và mã lỗi.
- docs/database-and-running.md: Docker, cấu hình, nâng cấp database, lệnh chạy và lỗi thường gặp.
- docs/implementation-report.md: báo cáo công việc và kiểm thử.
- docs/sql/: script schema và seed danh mục.

## Kiểm thử

Bộ kiểm thử gồm:

| Nhóm | Số test | Nội dung |
| --- | --- | --- |
| CompanyApiTests | 9 | JWT, quyền truy cập, upsert, quyền sở hữu, DTO công khai, mã số thuế trùng, validation, danh mục, xác minh, phân trang, health |
| CompanyEntityTests | 7 | Round-trip nội dung dài, quan hệ LAZY, enum chuỗi, timestamp, FK, unique, optimistic locking và validation |
| CompanyServiceApplicationTests | 1 | Spring context khởi động |

Kết quả: 17 test, 0 failures, 0 errors trên H2 ở chế độ PostgreSQL. Bộ 17 test cũng đạt trên PostgreSQL 16.15 trong container QA riêng, dùng tài khoản svc_company với ddl-auto=validate. Container này không dùng volume dữ liệu dự án và đã được dừng sau kiểm thử.

Kiểm tra SQL trên PostgreSQL 16:

- Chạy script schema hai lần: thành công.
- Chạy seed hai lần: lần đầu tạo 5 ngành nghề và 3 địa điểm; lần sau tạo 0 bản ghi.
- Đọc dữ liệu bằng svc_company: thành công.
- Unique mã số thuế, unique chủ sở hữu và khóa ngoại chặn dữ liệu sai.
- Hibernate khởi tạo EntityManagerFactory thành công bằng schema từ script.

Lệnh kiểm thử mặc định từ thư mục service:

```powershell
.\mvnw.cmd test
```

Môi trường thực thi đã dùng Maven 3.10.0 có sẵn với JAVA_HOME đặt về JDK 21.0.10. Ban đầu Maven chọn JDK không hỗ trợ release 21; sau khi đặt lại JAVA_HOME, mã nguồn biên dịch và test chạy thành công.

Đóng gói JAR đã thành công sau khi tải bổ sung dependency Maven: target/company-service-0.0.1-SNAPSHOT.jar. Lần chạy package cuối dùng -DskipTests vì bộ 17 test đã chạy đạt ngay trước đó; JAR đã được Spring Boot repackage để chạy bằng java -jar.

## Quyết định và giới hạn

- Mô hình hiện tại là một recruiter sở hữu một công ty. Nhiều recruiter trong một doanh nghiệp cần bảng thành viên và quy tắc phân quyền riêng.
- Xác minh hiện là luồng trạng thái quản trị; chưa có upload hồ sơ pháp lý hoặc lịch sử người duyệt/lý do từ chối.
- API danh mục chỉ đọc. Dữ liệu được quản trị bằng SQL; seed chỉ là dữ liệu mẫu.
- JWT được kiểm tra tại chỗ. Thu hồi quyền/khóa tài khoản ở auth-service chưa làm access token hiện hành mất hiệu lực tức thời.
- Chưa thêm upload ảnh/S3, Kafka publisher hoặc API xóa công ty.
- Bảng outbox trong init chung được giữ lại, chưa có cơ chế phát sự kiện.
- Chưa có contracts/openapi.yaml trong repository; API được ghi lại trong docs/api.md, chưa thể xác minh đầy đủ hợp đồng FE ngoài các endpoint đã ghi trong quy tắc dự án.
- Database thật của người dùng cần chạy script nâng cấp trước khi khởi động bản service có cột version.
