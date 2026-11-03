# Báo cáo triển khai Job Posting Service

Mỗi file DOCX báo cáo phần đã thực hiện thuộc một giai đoạn trong completion-plan.md, gồm thay đổi, kết quả kiểm tra và việc còn lại. Các file không xác nhận toàn bộ giai đoạn hay MVP đã hoàn thành.

- `00_baseline_va_hop_dong_api.docx`: baseline JDK 21 và hợp đồng API tạo draft.
- `01_database_va_entity.docx`: model, migration và kiểm thử PostgreSQL.
- `02_xac_thuc_dto_va_loi.docx`: JWT, Company Client, validation và phản hồi lỗi.
- `03_tao_draft_va_kiem_thu.docx`: endpoint tạo draft, transaction và kết quả kiểm thử.

Ngày báo cáo: 30/10/2026. Bộ test chính: 12/12 đạt; kiểm tra context trên database sạch: 1/1 đạt; executable JAR: package thành công. Company Service dùng HTTP stub trong test.

Các DOCX đã được kiểm tra ZIP, XML, khả năng đọc lại bằng python-docx và nội dung. Chưa kiểm tra trực quan các trang vì renderer trả lỗi thiếu LibreOffice soffice.exe. Log lỗi ở `target/docx-render.log`; cần render và duyệt tất cả trang khi có công cụ phù hợp.

Nguồn tạo báo cáo: `build_reports.py`. Dùng Python của Codex primary runtime để chạy; không cần cài thư viện vào repository. Khi cập nhật số liệu hoặc nội dung, chạy lại builder và kiểm tra lại file đầu ra.

Hợp đồng chuẩn là `contracts/openapi.yaml` ở gốc repo. `docs/openapi.yaml` của service là bản sao để đọc cùng tài liệu; khi thay đổi phải đồng bộ hai file.

## Báo cáo cập nhật ngày 31 tháng 10 năm 2026

Các file ngày 30/10 bên trên giữ nguyên làm lịch sử; kết quả mới nhất nằm trong ba báo cáo sau, tạo bằng `build_rest_reports.py`:

- `03_crud_va_vong_doi_20261031.docx`: CRUD recruiter, vòng đời, version và expiration.
- `04_search_va_saved_jobs_20261031.docx`: public search, catalog, visibility TTL và saved jobs.
- `07_tai_lieu_api_va_kiem_thu_20261031.docx`: 18 REST operation, hợp đồng, tài liệu, health/readiness và kiểm thử.

Kết quả mới nhất: 27/27 test chính đạt, thêm 1/1 test context trên database sạch, JAR package đạt. Payment/quota hoãn theo yêu cầu; không xác nhận hoàn thành gRPC, Kafka/outbox, Docker hay tích hợp FE/service thật.

Các DOCX mới cũng chưa được render kiểm tra trực quan vì thiếu LibreOffice; log ở `target/rest-docx-render.log`. Markdown API, quyết định thiết kế và báo cáo kiểm thử là tài liệu có thể đọc trực tiếp để review nội dung.
