# Company Service

Company service quản lý hồ sơ doanh nghiệp, danh mục ngành nghề/địa điểm và trạng thái xác minh. Dịch vụ dùng Java 21, Spring Boot 4.1.2, Spring Data JPA, Spring Security và PostgreSQL.

## Tài liệu

- [API và dữ liệu mẫu](api.md)
- [Khởi chạy, database và xử lý lỗi](database-and-running.md)
- [Công việc đã thực hiện và kết quả kiểm thử](implementation-report.md)
- [SQL tạo/nâng cấp schema company](sql/01_company_schema.sql)
- [Dữ liệu danh mục mẫu cho môi trường phát triển](sql/02_reference_data.sql)

## Chức năng

- Recruiter xem và tạo/cập nhật hồ sơ của chính mình qua GET/PUT.
- Tra cứu thông tin công ty công khai theo UUID.
- Đọc danh mục ngành nghề và địa điểm.
- Recruiter gửi yêu cầu xác minh; admin duyệt hoặc từ chối.
- Admin xem danh sách công ty, lọc trạng thái xác minh và phân trang.
- Kiểm tra chữ ký, hạn dùng và quyền của JWT từ auth-service.
- Kiểm tra dữ liệu đầu vào, mã số thuế duy nhất và quan hệ danh mục.
- Mỗi user recruiter có tối đa một hồ sơ công ty; cột version ngăn ghi đè khi hai giao dịch cập nhật đồng thời.
- GET /health kiểm tra tiến trình; GET /ready kiểm tra kết nối database.

Port mặc định: 3003. Database: searchjob_company, schema: company. PostgreSQL trong Docker được công bố ra máy tại localhost:15432.

## Phạm vi tích hợp

Các endpoint GET/PUT /api/v1/recruiter/company và GET /api/v1/companies/{id} theo quy tắc dự án trong .agents/rules/talent-ai-overview.md. Repository hiện chưa có contracts/openapi.yaml; tài liệu API trong thư mục này mô tả chính xác implementation hiện tại. Các API danh mục và xác minh là phần mở rộng của company service.

Service xác thực JWT tại chỗ, không đọc database auth. Thay đổi quyền hoặc khóa tài khoản tại auth-service chưa được đồng bộ tức thời tới access token còn hạn. Chưa bổ sung upload file, Kafka publisher, API xóa công ty hoặc quản lý nhiều recruiter trong cùng một doanh nghiệp.
