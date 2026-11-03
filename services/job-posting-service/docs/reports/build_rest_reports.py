"""Create the separate stage reports for the REST API release on 31 October 2026."""
from build_reports import build_report

REPORTS = [
    (
        "03_crud_va_vong_doi_20261031.docx",
        "Báo cáo giai đoạn 3 cập nhật",
        "CRUD và vòng đời tin tuyển dụng",
        "Đã triển khai REST API quản lý tin của recruiter và vòng đời publish trực tiếp. Payment và quota được tạm bỏ theo yêu cầu. Việc phát sự kiện qua Kafka vẫn thuộc giai đoạn tích hợp sau.",
        [
            ("Kết quả triển khai", [
                "Bổ sung GET danh sách và chi tiết, PUT thay nội dung, DELETE soft delete và POST publish, pause, resume, close. Tất cả truy vấn recruiter ràng buộc company lấy qua REST từ Company Service, role và permission từ JWT.",
                "Draft linh hoạt; publish/resume và sửa ACTIVE yêu cầu công ty VERIFIED, nội dung bắt buộc và deadline tương lai. Nếu không thương lượng phải có đủ khoảng lương. CLOSED và EXPIRED là trạng thái cuối.",
                "PUT và command yêu cầu version; DELETE nhận version trong query. Stale version trả 409, job khác công ty trả 404. PUT thay toàn bộ nội dung và skills, không dùng như PATCH."
            ]),
            ("Lựa chọn và trade off", [
                "Chọn PUT để có semantics rõ cho field bị bỏ qua; đổi lại FE phải gửi đủ form và reload khi conflict. Skills cập nhật theo chênh lệch để tránh xóa rồi insert lại cùng khóa ghép trong một flush.",
                "Soft delete giữ dữ liệu và tham chiếu, đổi lại cần retention policy sau này. Delete lặp với tin đã xóa của công ty mình trả 204; không mở endpoint khôi phục.",
                "GET tính EXPIRED trực tiếp theo deadline và không ghi DB. Worker đồng bộ cột trạng thái theo batch với SKIP LOCKED; tăng version một lần. Clock UTC dùng microsecond để nhất quán với PostgreSQL tại đúng biên deadline."
            ]),
            ("Kiểm thử và bằng chứng", [
                "Bộ kiểm thử toàn service đạt 27 trên 27; kiểm tra ownership, permission, stale update, rollback sửa ACTIVE sai, skill diff, soft delete, transition sai và expiration chạy hai worker đồng thời.",
                "Migration V1 tới V3 trên database sạch đạt thêm 1 test context. Đóng gói JAR thành công. Log ở target/rest-api-test.log, target/rest-clean-migration.log và target/rest-package.log."
            ]),
            ("Giới hạn", [
                "Company Service dùng HTTP stub trong test. Chưa nghiệm thu FE và liên service thật, chưa phát event lifecycle và chưa làm gRPC. Chi tiết API ở docs/api.md; lý do và các phương án thay thế ở docs/design-decisions.md."
            ]),
        ],
    ),
    (
        "04_search_va_saved_jobs_20261031.docx",
        "Báo cáo giai đoạn 4",
        "Public search danh mục và saved jobs",
        "Đã triển khai API public list/detail, danh mục category/skill và saved jobs. Query áp dụng visibility trong SQL để phân trang và tổng số phản ánh đúng tập tin được phép hiển thị.",
        [
            ("Tính năng đã hoàn thiện", [
                "Search hỗ trợ keyword, category, location, khoảng lương và currency, lương thương lượng, experience level, job type, work mode và company. Page bắt đầu từ 0, size từ 1 đến 100, sort allowlist và ID tie breaker.",
                "Public list trả summary để giảm payload, detail có nội dung và tên skills. GET không tăng counter hoặc ghi database. Catalog category trả danh sách; skills có lọc tên và phân trang.",
                "Saved jobs gắn user từ JWT, chỉ cho role CANDIDATE. Lưu cùng job nhiều lần hoặc đồng thời vẫn một row và trả 200. Bỏ lưu lặp trả 204. Tin không còn public bị ẩn nhưng row lưu vẫn giữ."
            ]),
            ("Lựa chọn và trade off", [
                "Search dùng PostgreSQL Specification thay vì thêm Elasticsearch. Keyword là substring literal không phân biệt hoa thường, không bỏ dấu hay ranking; cần benchmark trước khi kết luận đạt SLA.",
                "Lọc tiền dùng inclusive overlap, bắt buộc cùng currency và loại negotiable khỏi numeric range. Không quy đổi tiền tự động. Offset pagination dễ dùng cho FE nhưng có thể trượt giữa trang khi dữ liệu thay đổi.",
                "Company visibility được kiểm tra lại bằng REST và lưu projection có TTL 2 phút. Tránh N+1 REST và giữ count/page chính xác; đổi lại có độ trễ thu hồi và có thể ẩn tin khi Company outage hoặc backlog. GET không refresh; hết TTL hoặc lỗi kiểm tra thì ẩn.",
                "Saved jobs dùng INSERT ON CONFLICT để xử lý race ở DB, đổi lại phụ thuộc PostgreSQL. Row bị ẩn không tự xóa để tin pause rồi resume có thể xuất hiện lại."
            ]),
            ("Kiểm thử", [
                "Trong bộ 27 test đạt, đã kiểm tra literal wildcard, salary overlap/currency, phân trang ổn định, projection hết TTL và Company mất xác minh, sáu yêu cầu lưu đồng thời, user isolation và saved visibility.",
                "Public list dùng tối đa 2 SQL query và recruiter list tối đa 3 ở trang được đo trong test, không tăng theo số item. Chưa đo p95 trên 10000 tin, chưa nghiệm thu FE/BFF hoặc Company thật."
            ]),
        ],
    ),
    (
        "07_tai_lieu_api_va_kiem_thu_20261031.docx",
        "Báo cáo phần bàn giao REST API",
        "Hợp đồng tài liệu và kết quả kiểm thử",
        "Bản REST hiện có 18 thao tác gồm recruiter CRUD và lifecycle, public jobs, saved jobs, danh mục và health/readiness. Không dùng kết quả này để đánh dấu toàn bộ Job Posting Service hoặc mốc B hoàn thành.",
        [
            ("Hợp đồng và tài liệu", [
                "OpenAPI 3.0.3 phiên bản 0.2.0 được tạo tại docs/openapi.yaml và đồng bộ contracts/openapi.yaml ở gốc repo. Đã parse YAML bằng SnakeYAML, kiểm tra 18 operationId không trùng và mọi local reference tồn tại.",
                "docs/api.md có bảng endpoint và quyền, body mẫu, response, lỗi, version, salary/search và chính sách saved jobs. docs/design-decisions.md giải thích lựa chọn, phương án thay thế và trade off về ownership, consistency, PUT, search, concurrency và vận hành.",
                "README và docs/database-and-running.md được cập nhật cho migration V3, biến môi trường, TTL và scheduler. Ba báo cáo riêng được tạo cho phần CRUD, public/saved jobs và bàn giao REST."
            ]),
            ("Kết quả kiểm tra", [
                "27 test đạt, không lỗi hoặc bỏ qua. Test gọi HTTP thật tới Spring và truy vấn PostgreSQL 17 thật; Company được mô phỏng bằng HTTP stub. Các tình huống gồm concurrency và biên deadline.",
                "Database sạch jobs_rest_clean chạy migration V1 tới V3 và context thành công. JAR được đóng gói tại target/job-posting-service-0.0.1-SNAPSHOT.jar. Log chính ở target/rest-api-test.log, target/rest-clean-migration.log, target/rest-package.log."
            ]),
            ("Health và readiness", [
                "GET /health không phụ thuộc DB; GET /ready kiểm tra SELECT 1. Company outage không làm cả instance unready vì catalog và public projection còn có thể phục vụ; riêng recruiter trả 503 khi không xác định được company.",
                "Scheduler có hai thread; expiration theo batch 100 mỗi 30 giây, Company refresh tối đa 100 công ty mỗi 30 giây và TTL 2 phút. Nhiều instance có thể kiểm tra trùng công ty; timestamp upsert ngăn quan sát cũ ghi đè mới, không bảo đảm exactly once cho HTTP polling."
            ]),
            ("Phạm vi còn lại", [
                "Payment và quota đang hoãn theo yêu cầu. Chưa triển khai gRPC, Kafka/outbox, Docker release hoặc benchmark SLA; chưa nghiệm thu FE và các service thật. Theo dõi tiếp trong docs/completion-plan.md."
            ]),
        ],
    ),
]

if __name__ == "__main__":
    for report in REPORTS:
        build_report(*report, report_date="31 tháng 10 năm 2026")
