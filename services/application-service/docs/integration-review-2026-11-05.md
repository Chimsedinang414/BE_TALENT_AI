# Application Service — cập nhật 05/11/2026

## Trạng thái hiện tại

Application dùng Cloudinary cho toàn bộ snapshot CV và nhận đúng metadata từ
Profile: `fileUrl`, `storageProvider`, `cloudinaryPublicId`, cùng thông tin chủ sở
hữu, loại file, kích thước và phiên bản. Không còn nhánh tương thích storage cũ
hay trường phân biệt provider trong entity application.

Xem [cấu hình Cloudinary và kiểm thử](cloudinary-storage.md).

Nghiệp vụ đã có: nộp đơn, chống nộp trùng bằng unique constraint, snapshot hồ sơ/job,
snapshot CV riêng tư, danh sách theo candidate/job, chi tiết, lịch sử, tải CV, rút
đơn, state machine recruiter và optimistic locking. Application, history và outbox
được ghi cùng transaction; lỗi rollback có bước dọn snapshot.

## Quan hệ và các phần cần hoàn thiện

| Thành phần | Quan hệ với Application | Trạng thái |
| --- | --- | --- |
| Auth | Xác minh JWT cục bộ, đọc roles/permissions | Cách tạo key và các quyền application khớp khi dùng chung JWT_SECRET; chưa kiểm thử token thật xuyên service. |
| Profile | REST candidate/profile và cvs/{id}, chuyển tiếp bearer ứng viên | Đã đồng bộ metadata Cloudinary và kiểm tra ownership. Test dùng HTTP fixture theo response Profile. |
| Cloudinary | Tạo raw asset authenticated độc lập, link tải ký hạn 5 phút | Đã triển khai; test dùng SDK mock và kiểm tra chữ ký SDK thật, chưa gọi tài khoản thật. |
| Company | REST recruiter/company, lấy data.id | Endpoint và response khớp code Company; giới hạn dữ liệu theo công ty. |
| Job Posting | gRPC GetJobStatus và GetJobSnapshot | Đã thêm server TLS/service token; kiểm thử với PostgreSQL và JobClient thật của Application. Cần cấu hình transport/token tương ứng khi chạy các service. |
| Notification | Nhận sự kiện ứng tuyển | Service mới có .gitkeep; Application chưa có outbox publisher. |
| AI Matching | Chưa có lời gọi/consumer trong luồng hiện tại | Service mới có .gitkeep. |
| Payment | Không có liên hệ trực tiếp trong Application | Quyền đăng tin/quota cần được chốt ở phạm vi Job/Payment. |
| Gateway/FE | REST Application cổng 3005 | Gateway chưa có implementation; contract root chưa tổng hợp các API Application. |
| PostgreSQL | Database searchjob_applications, schema application | Flyway V1; snapshot public ID lưu trong resume_object_key. |

Các việc tiếp theo: chạy end-to-end với các service thật,
tổng hợp OpenAPI/Gateway, rồi triển khai outbox relay và consumer chống xử lý lặp.
Readiness kiểm tra DB và Cloudinary; UP chưa xác nhận Job/Profile/Company sẵn sàng.

## Kiểm thử

Bộ test gồm 19 API integration với PostgreSQL thật, 4 gRPC transport và 7 storage.
Lỗi khởi tạo lớp abstract của test gRPC đã sửa; fixture TLS localhost thuộc phạm vi
Application và không còn phụ thuộc thư mục test của Job Posting.

Các test API giả lập Profile, Company, Job gRPC và Cloudinary SDK boundary. Chúng
kiểm tra phân quyền, duplicate/concurrency, state machine, rollback, outbox, snapshot
sau khi xóa nguồn và readiness. Chưa phải nghiệm thu toàn bộ hệ thống chạy thật.

Máy kiểm tra có JAVA_HOME mặc định trỏ JDK 17; build sử dụng JDK 21 trong tiến trình
riêng. Maven Wrapper trên máy hiện tại lỗi Cannot index into a null array, nên dùng
Maven có sẵn trong cache để kiểm chứng. Không đổi cấu hình Java lâu dài của máy.
