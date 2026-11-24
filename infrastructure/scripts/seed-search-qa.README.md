# Bộ dữ liệu kiểm thử tìm việc

Đã nạp vào PostgreSQL Docker local ngày 09/11/2026 (Asia/Bangkok).
Không sửa các tin, tài khoản hoặc công ty có sẵn. Nhận diện tin mới bằng tiền tố `[QA]` và UUID `fa300000-0000-4000-8000-…`.

## Tài khoản

Mật khẩu chung cho các tài khoản giả lập dưới đây: `QaSearch2026!`. Chỉ dùng local.

| Email | Vai trò / dữ liệu |
| --- | --- |
| qa-search-recruiter1@example.com | QA Search Technology: đúng 17 tin chưa xóa, thêm 1 tin đã xóa mềm |
| qa-search-recruiter2@example.com | QA Search Đa Ngành: 28 tin đang tuyển, công ty không logo |
| qa-search-recruiter3@example.com | QA Search Chưa Đăng Tin: 0 tin |
| qa-search-candidate1@example.com | Ứng viên, hồ sơ submitted vào tin 001 |
| qa-search-candidate2@example.com | Ứng viên, hồ sơ reviewing vào tin 001 |
| qa-search-candidate3@example.com | Ứng viên, hồ sơ shortlisted vào tin 001 |

UUID tài khoản: `fa200000-0000-4000-8000-` + số thứ tự 12 chữ số (recruiter 1–3, candidate 4–6).
UUID công ty: `fa100000-0000-4000-8000-` + số thứ tự recruiter 12 chữ số.

## Các ca kiểm thử

Tổng cộng **46 tin**, trong đó **40 tin đang tuyển công khai**, gồm **25 tin Software Engineering (CNTT)**, 6 Kế toán, 3 Marketing, 2 Kinh doanh, 1 Nhân sự, 1 Logistics, 1 Data and AI và 1 Product and Design.

UUID tin: `fa300000-0000-4000-8000-` + số thứ tự bên dưới đủ 12 chữ số.
Ví dụ tin 1: `fa300000-0000-4000-8000-000000000001`.

| Tin | Điều kiện |
| --- | --- |
| 1 | Automation Tester, CNTT, Đà Nẵng, 10–20 triệu, JUNIOR, FULL_TIME, ONSITE; JD ghi 1–2 năm/Nhân viên; có 3 hồ sơ |
| 2 | Quality Assurance Engineer: Selenium chỉ nằm trong JD/yêu cầu/kỹ năng, không có trong tiêu đề |
| 3 | Business Analyst |
| 4 | Manual Tester QA tại Đà Nẵng |
| 5–8 | Bốn Developer cùng lương 15–25 triệu và cùng thời điểm đăng/tạo để kiểm thử sắp xếp khi trùng giá trị |
| 9, 31, 40 | Lương thỏa thuận |
| 10 | Fixture XSS: script và onerror chỉ gán `window.__qaSearchXssExecuted=true`, không gửi dữ liệu ra ngoài; giao diện phải vô hiệu hóa chúng |
| 11 | Còn 2 ngày hết hạn tính từ lúc seed |
| 12 | Tiêu đề đúng 200 ký tự |
| 13 | PAUSED |
| 14 | CLOSED |
| 15 | EXPIRED, deadline đã qua |
| 16 | DRAFT đủ thông tin |
| 17 | DRAFT thiếu mô tả công việc |
| 18 | Đã xóa mềm |
| 19–31 | Thêm 13 tin CNTT, nhiều cấp bậc/hình thức; các mốc lương 10, 15, 20, 25, 30, 40, 50 triệu, có khoảng và giá trị bằng nhau |
| 32–37 | Kế toán tổng hợp, thuế, công nợ, trưởng, nội bộ, thực tập |
| 38–40 | Marketing |
| 41–42 | Developer thuộc ngành Kinh doanh, dùng phân biệt lọc từ khóa và ngành CNTT |
| 43–46 | Nhân sự, Logistics, Data Analyst, UI UX Designer |

Địa điểm dùng cả chuỗi hiển thị và bảng địa chỉ có province_id: Đà Nẵng `1000048`, Hà Nội `1000001`, TP.HCM `1000079`, Hải Phòng `1000031`, Huế `1000046`, Cần Thơ `1000092`.
Danh mục CNTT hiện có tên **Software Engineering**, ID `1`. Các danh mục mới lấy ID thực từ database, không hardcode trên giao diện.
Các tin đều có JD HTML gồm chữ đậm và danh sách, trừ bản nháp thiếu JD. Các tin cùng công ty dùng kiểm thử tin liên quan. Các tin công khai được đăng trong 24 giờ tại thời điểm seed.
Tạo tin trùng tiêu đề bằng `[QA] Automation Tester` trên recruiter1.

## Giới hạn mô hình hiện tại

- Backend chỉ có `experienceLevel` (INTERN/FRESHER/JUNIOR/MIDDLE/SENIOR/EXPERT), không có hai trường độc lập cho số năm kinh nghiệm và cấp bậc Nhân viên. Tin 1 dùng JUNIOR và ghi 1–2 năm/Nhân viên trong yêu cầu; chưa thể xác nhận bộ lọc kết hợp hai trường độc lập bằng dữ liệu seed.
- Không có trường `featured` trên job_posts/API hiện tại. Có tin mới trong 24 giờ; chưa tạo được cờ nổi bật thực sự.
- Ba hồ sơ ứng tuyển là bản ghi/snapshot phục vụ kiểm thử danh sách, trạng thái, đếm và xóa mềm. Chưa tạo CV trong object storage hoặc hồ sơ MongoDB; không dùng chúng để kiểm thử tải CV hay quy trình nộp hồ sơ mới đầy đủ.
- Mốc lương ngoài phần yêu cầu đã cung cấp chưa được chỉ rõ; bộ dữ liệu có các mốc phổ biến và các biên 15–25 triệu.
- Dữ liệu cũ vẫn tồn tại nên tổng kết quả toàn hệ thống sẽ lớn hơn 40; lọc companyId của hai công ty QA để đối chiếu riêng bộ dữ liệu.
- Phân trang CNTT có 25 tin QA: đủ 3 trang khi size=10; backend mặc định size=20 nên chỉ 2 trang nếu không đổi kích thước trang.

## Chạy lại

Từ thư mục BE_TALENT_AI:

```powershell
docker cp infrastructure/scripts/seed-search-qa.sql searchjob-postgres:/tmp/seed-search-qa.sql
docker exec searchjob-postgres psql -U postgres -d postgres -v ON_ERROR_STOP=1 -f /tmp/seed-search-qa.sql
```

Script dùng UUID cố định và ON CONFLICT DO NOTHING để không ghi đè các tin đã kiểm thử. Chạy lại không đặt lại deadline, trạng thái, mật khẩu hoặc sửa các tin đã thay đổi; assertion sẽ báo nếu số tin không còn đúng như ban đầu. Mỗi database dùng transaction riêng; không phải transaction phân tán.

## Đã xác minh

- Đăng nhập recruiter1 và recruiter3 qua auth API thành công.
- API Tin của tôi recruiter1 trả đúng 17; recruiter3 trả 0.
- API công khai trả 12 tin công ty 1 + 28 tin công ty 2.
- Bộ lọc kết hợp CNTT + Đà Nẵng + 10–20 triệu + JUNIOR + FULL_TIME của công ty 1 trả đúng tin 1.
- Tìm Selenium trong công ty 1 trả tin 2 dù tiêu đề không có Selenium.
- API chi tiết công khai của cả 6 tin 13–18 trả 404.
- API hồ sơ của tin 1 trả đúng 3 ứng tuyển.

Chưa xác minh giao diện trình duyệt, sanitize XSS, tải CV hoặc huy hiệu nổi bật.
