# Báo cáo kiểm thử REST API ngày 31 tháng 10 năm 2026

## Cập nhật ngày 03/11/2026: xác minh một lần

- Xác minh công ty không còn TTL. Migration V4 bỏ cột `valid_until`; V1–V3 giữ nguyên.
- Worker chỉ đồng bộ trạng thái Company; lỗi HTTP giữ kết quả đã biết, không tự ẩn tin.
- Company chỉ yêu cầu xác minh lại khi đổi tên hoặc mã số thuế; sửa mô tả vẫn giữ VERIFIED.
- Đã chạy lại 27 test Job Posting trên PostgreSQL thử nghiệm, gồm nâng cấp V4 và kiểm tra không hết hạn sau 121 giây: tất cả đạt.
- Đã chạy 9 Company API test trên H2: tất cả đạt, gồm sửa mô tả, đổi tên, khôi phục tên cũ, duyệt lại và đổi mã số thuế.
- Các kết quả bên dưới là báo cáo lịch sử của ngày 31/10; hành vi TTL được thay thế bởi cập nhật này. Chưa kiểm tra tích hợp hai service thật; Job Posting dùng HTTP stub cho Company.

Đã kiểm tra REST API, migration và đóng gói bằng JDK 21, Spring Boot 4.1.2 và PostgreSQL 17.6 local trên Windows. Kết quả hiện tại không xác nhận tích hợp FE, Auth/Company thật hoặc toàn mốc A/B.

## Kết quả

| Kiểm tra | Kết quả | Bằng chứng |
| --- | --- | --- |
| Bộ test chính | 27 chạy, 0 failure, 0 error, 0 skip | `target/rest-api-test.log`, `target/surefire-reports` |
| Migration V1–V3 từ schema sạch | 1 context test đạt trên jobs_rest_clean | `target/rest-clean-migration.log` |
| Nâng cấp schema đã có V1/V2 và outbox | V3 thành công, Hibernate validate đạt | `target/rest-api-test.log`, Flyway history trong jobs_test |
| Đóng gói | Executable JAR thành công | `target/rest-package.log` |
| OpenAPI | Parse SnakeYAML đạt, 18 operationId không trùng, local refs hợp lệ | `docs/generate_openapi.py`, kiểm tra độc lập bằng SnakeYAML |
| Đồng bộ hợp đồng | Hai bản root/service có SHA256 giống nhau | `contracts/openapi.yaml` ở root và `docs/openapi.yaml` ở service |
| Số SQL query | Trang public list tối đa 2, recruiter list tối đa 3 trong test | `listQueriesDoNotGrowPerJob` |
| DOCX | ZIP/XML và đọc lại python-docx đạt; render chưa đạt do thiếu soffice.exe | `target/rest-docx-render.log` |

## Tình huống được kiểm tra

- Tạo draft rỗng hoặc có skills và lương thương lượng; kiểm tra validation input, category/skill không tồn tại, trùng skill và deadline quá hạn.
- JWT thiếu/sai/hết hạn, role hoặc permission thiếu; permission theo read/update/delete; recruiter khác công ty không get/put/delete/publish được.
- PUT thay skills theo chênh lệch ID, giữ skill tham chiếu, stale version và conflict; sửa ACTIVE sai bị rollback, không làm mất nội dung đang hiển thị.
- Publish/pause/resume/close, invalid transition, version thiếu, company chưa VERIFIED; publish thương lượng không có range hợp lệ, không thương lượng thiếu range bị chặn.
- Soft delete ẩn ngay, giữ row/audit, lặp delete owned row trả 204; public GET không tăng counter hoặc version.
- Deadline bằng now ẩn ngay mà GET không đổi cột status; recruiter effective status/filter nhất quán; expire hai lần hoặc hai worker cùng lúc chỉ tăng version một lần.
- Company projection hết TTL, REJECTED, khôi phục VERIFIED và HTTP 503; public GET không gọi REST Company.
- Salary inclusive overlap, yêu cầu currency, không quy đổi tiền, keyword có ký tự `%` được coi literal, các bộ lọc kết hợp, phân trang có ID tie-breaker, query/sort/UUID sai trả 400.
- Saved job sáu request lưu đồng thời vẫn một row, list và delete tách theo user JWT, bỏ lưu lặp, role CANDIDATE, ẩn khi pause và hiện lại sau resume.
- Category, skill search, health và readiness HTTP thành công.

## Lỗi phát hiện và cách xử lý

Lần chạy test biên deadline phát hiện public SQL đã ẩn nhưng Java còn báo ACTIVE khi timestamp nanosecond bị PostgreSQL làm tròn về microsecond. Clock của nghiệp vụ được chuẩn hóa UTC microsecond; test Clock cũng dùng microsecond. Test biên sau sửa đạt cùng với toàn bộ bộ kiểm thử.

## Cách tái hiện

Chỉ dùng database thử nghiệm riêng. Bộ test cũ kiểm tra giữ outbox nên database jobs_test cần bảng infrastructure outbox trước lần migrate đầu tiên. Các test REST mới dọn các fixture thuộc hai company ID riêng và có ghi dữ liệu; không chạy trên database vận hành.

Thiết lập JAVA_HOME JDK 21, DB_URL trỏ database thử nghiệm, DB_USERNAME, DB_PASSWORD, JWT_SECRET và JOBS_SCHEDULING_ENABLED=false. Chạy `.\mvnw.cmd -B test`. Sau khi test đạt, chạy `.\mvnw.cmd -B -DskipTests package`.

Để kiểm tra schema sạch không có outbox, tạo database mới với schema jobs rồi chạy `.\mvnw.cmd -B -Dtest=JobPostingServiceApplicationTests test`. Context test này kiểm tra Flyway và JPA validate, không thay thế kiểm thử toàn bộ API. Worker được gọi trực tiếp với Clock kiểm soát trong test; chưa đo độ trễ chạy timer ngoài môi trường thật.

## Giới hạn

Company Service là HTTP stub, không phải service thật. Chưa chạy browser/FE/BFF hoặc JWT do Auth thật phát. Số query đạt không chứng minh p95 dưới 200 ms trên 10000 tin; chưa benchmark hoặc kiểm tra query plan. Chưa mô phỏng DB outage cho readiness 503, timer production, Company network timeout thật hoặc tải dài hạn.

Payment/quota đang hoãn. gRPC, Kafka/outbox, Docker release và telemetry chưa được xác nhận bởi bản REST này. Công cụ render DOCX còn thiếu; chưa khẳng định bố cục các trang đã được kiểm tra.
