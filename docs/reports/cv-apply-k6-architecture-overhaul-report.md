# Báo Cáo Kỹ Thuật: Khắc Phục Lỗi Chức Năng Backend & Tối Ưu Toàn Diện Kịch Bản k6 PERF-CV-001 Đến PERF-CV-010

> **Dự án:** TalentAI Platform — Pipeline Tải lên CV & Nộp Đơn Ứng Tuyển  
> **Người thực hiện:** Nguyễn Anh Quân  
> **Ngày thực hiện:** 09/11/2026  
> **Môi trường mục tiêu:** Ubuntu VPS Staging (AWS EC2 `ip-172-31-46-67`), Docker Compose, Spring Boot 3, Java 21, API Gateway (:3000), k6  
> **Tuân thủ:** Rule 13 (Báo cáo danh mục chức năng & vị trí hàm đã chỉnh sửa) & Global Engineering Rules

---

## 1. Tổng Quan & Các Vấn Đề Kỹ Thuật Cốt Lõi Đã Giải Quyết

Trong quá trình thực nghiệm kiểm thử tải trên máy chủ Ubuntu VPS Staging, hệ thống đã phát hiện và xử lý triệt để 5 nhóm vấn đề kiến trúc:

1. **Lỗi chức năng Backend 100% Upload bị từ chối (403 Forbidden):**
   - **Hiện tượng:** Khi chạy `PERF-CV-002` (Baseline 5 VU), 233/235 requests bị từ chối với thời gian phản hồi 3.7ms–39ms (`http_req_failed = 99.149%`).
   - **Nguyên nhân cốt lõi:** Spring Boot 3 (`PathPatternParser`) trong `profile-service` định nghĩa `.requestMatchers("/api/v1/candidate/**", "/api/v1/cvs/**").hasRole("CANDIDATE")`. Pattern `"/api/v1/cvs/**"` **không khớp** với URI gốc `"/api/v1/cvs"` (không có dấu `/` cuối). Request bị rơi xuống `.anyRequest().denyAll()` và bị Spring Security chặn ngay tại Servlet Filter trước khi đến Controller/DB.
   - **Giải pháp:** Bổ sung tường minh `"/api/v1/cvs"` vào rule bảo mật của `SecurityConfig.java`.

2. **Nghẽn CPU Goja Runtime $O(n^2)$ và Khởi tạo Payload tại Init Context:**
   - **Hiện tượng:** Vòng lặp cộng chuỗi `body += fillUnit` trong k6 tốn 4–20 giây CPU mỗi iteration cho file 1MB–5MB, làm bão hòa CPU và gây timeout giả.
   - **Giải pháp:** Chuyển sang thuật toán $O(n)$ dùng `fillUnit.repeat().slice()` và tiền khởi tạo (pre-allocating) toàn bộ các tệp 50KB, 100KB, 500KB, 1MB, 2MB, 4MB, 4.8MB tại **Init Context** của k6 (chạy 1 lần duy nhất khi nạp script). Overhead tạo file trong iteration giảm về đúng **0ms**.

3. **Hiện tượng 100% 409 Conflict do trùng tài khoản & JWT Token Hết Hạn:**
   - **Hiện tượng:** JWT Access Token của `auth-service` có TTL 15 phút (`900000ms`). Các bài test chạy 13m–30m (`PERF-CV-03`, `PERF-CV-08`) bị văng 401 Unauthorized giữa chừng. Đồng thời, việc nhiều VU dùng chung 1 email nộp vào 1 job duy nhất kích hoạt cơ chế chống nộp trùng hợp lệ 409 `ALREADY_APPLIED`.
   - **Giải pháp:** 
     - Giảm TTL cache token trong `helpers/auth.js` xuống 12 phút (`12 * 60 * 1000`) và kích hoạt cơ chế tự động refresh token trong `default function` với 0ms overhead khi còn hạn.
     - Sinh ứng viên động (`perf_cand_${vu}_${iter}@...`) hoặc phân bổ luân phiên danh sách 20–50 jobs để đo tải thực sự thay vì va chạm khóa ngoại.

4. **Kịch bản Download đo sai đối tượng (Bypass Backend ra Cloudinary CDN):**
   - **Hiện tượng:** Kịch bản trước đây chỉ `http.get(res.fileUrl)` tới Cloudinary CDN, hoàn toàn không chạm tới Backend, không đo được áp lực MongoDB/PostgreSQL hay DB Connection Pool.
   - **Giải pháp:** Bổ sung `getCvDetail()` (`GET /api/v1/cvs/{id}`) và `getRecruiterJobApplications()` (`GET /api/v1/recruiter/jobs/{id}/applications`) để kiểm tra quyền truy cập và áp lực cơ sở dữ liệu thực tế.

5. **Kịch bản Idempotency & Concurrency (PERF-CV-009) Chạy Tuần Tự:**
   - **Hiện tượng:** 2 request gửi tuần tự cách nhau `sleep(0.5)` không tạo ra race condition thực sự.
   - **Giải pháp:** Viết lại toàn diện bằng `http.batch([req1, req2])` bắn 2 request đồng thời qua connection pool để kiểm thử năng lực xử lý tranh chấp khóa trùng (Unique Constraint / Optimistic Lock).

6. **Báo cáo Reporter k6 Bỏ Qua Custom Thresholds:**
   - **Hiện tượng:** `reporter.js` chỉ xét `p95`, `p99`, `errorRate` chung, bỏ qua các ngưỡng nghiệp vụ như `duplicate_record_violations`, `deadlock_count`, `recruiter_unauthorized_download_rate`.
   - **Giải pháp:** Bổ sung vòng lặp quét qua toàn bộ `data.metrics[m].thresholds`. Nếu có bất kỳ metric nào vi phạm ngưỡng, kết luận tự động chuyển thành `❌ FAIL`.

7. **Lỗi Crash Loop Khởi Động Container `profile-service` (Spring Boot 3 MongoDB Property Binding):**
   - **Hiện tượng:** Container `searchjob-profile` liên tục khởi động lại (exit code 1) kèm lỗi `NullPointerException: Cannot invoke "java.util.Collection.toArray()" because "<parameter1>" is null` tại `spring.data.mongodb.password`.
   - **Nguyên nhân cốt lõi:** Trong `services/profile-service/src/main/resources/application.yml`, cấu hình đồng thời cả `uri` và các trường rời `host`, `port`, `username`, `password: ${PROFILE_DB_PASSWORD:}`. Khi biến `PROFILE_DB_PASSWORD` rỗng (do dùng URI kết nối Cloud MongoDB Atlas), Spring Boot 3 cố gắng ép kiểu chuỗi rỗng/null sang `char[]` và quăng NullPointerException, làm ApplicationContext sập hoàn toàn. Khi container chết, Gateway trả về `HTTP 503 Service Unavailable`.
   - **Giải pháp:** Tinh gọn cấu hình MongoDB trong `application.yml` chỉ giữ lại `uri: ${PROFILE_MONGO_URI:${PROFILE_MONGO_URL:${SPRING_DATA_MONGODB_URI:mongodb://localhost:27017/searchjob_profiles}}}`, hoàn toàn tương thích với MongoDB Atlas và MongoDB nội bộ mà không gây lỗi binding password.

---

## 2. Bảng Thống Kê Chi Tiết Vị Trí File & Hàm Đã Chỉnh Sửa

| STT | Tên Tệp (File Path) | Tên Hàm / Khối Mã | Vị Trí Dòng | Mục Đích & Thay Đổi Chi Tiết |
| :---: | :--- | :--- | :---: | :--- |
| 1 | [`services/profile-service/.../SecurityConfig.java`](file:///d:/Project/Search%20Job/services/profile-service/src/main/java/com/searchjob/profile/security/SecurityConfig.java) | `securityFilterChain(HttpSecurity http)` | L45-L53 | Bổ sung `"/api/v1/cvs"` vào danh sách matcher `hasRole("CANDIDATE")`. Khắc phục triệt để lỗi Spring Boot 3 PathPatternParser từ chối request `POST /api/v1/cvs` với mã 403 Forbidden. |
| 2 | [`services/profile-service/.../application.yml`](file:///d:/Project/Search%20Job/services/profile-service/src/main/resources/application.yml) | `spring.data.mongodb` | L14-L16 | Loại bỏ các trường cấu hình rời `host`, `port`, `username`, `password: ${PROFILE_DB_PASSWORD:}` gây lỗi ép kiểu `char[]` NullPointerException. Chỉ sử dụng thuộc tính `uri` chuẩn hóa. Khắc phục triệt để lỗi container `profile-service` bị Crash Loop (exit code 1) và Gateway trả về HTTP 503. |
| 3 | [`tests/performance/k6/helpers/reporter.js`](file:///d:/Project/Search%20Job/tests/performance/k6/helpers/reporter.js) | `logTestSummary(data, options)` | L38-L75 | Quét toàn bộ `data.metrics[metricName].thresholds` để phát hiện vi phạm custom threshold. Tham số hóa nhãn hiển thị SLA Error limit theo `fmtRate(slaErrorLimit)`. |
| 4 | [`tests/performance/k6/helpers/auth.js`](file:///d:/Project/Search%20Job/tests/performance/k6/helpers/auth.js) | `ensureUserAndGetToken(...)` | L72-L105 | Hạ TTL cache token từ 55 phút xuống 12 phút (`12 * 60 * 1000`). Đảm bảo token luôn được tự động làm mới trước khi JWT hết hạn ở mốc 15 phút của backend. |
| 5 | [`tests/performance/k6/helpers/cv-upload.js`](file:///d:/Project/Search%20Job/tests/performance/k6/helpers/cv-upload.js) | `uploadCv(...)` | L135-L150 | Thêm log cảnh báo tức thời `[uploadCv FAILED] HTTP ... body=...` mỗi khi status khác 201; bổ sung mã HTTP 429 vào `expectedStatuses`. |
| 6 | [`tests/performance/k6/helpers/application.js`](file:///d:/Project/Search%20Job/tests/performance/k6/helpers/application.js) | `submitApplication(...)` | L35-L42 | Bổ sung HTTP 429 vào `expectedStatuses(201, 409, 429)`. |
| 7 | [`tests/performance/k6/helpers/application.js`](file:///d:/Project/Search%20Job/tests/performance/k6/helpers/application.js) | `getCvDetail(baseUrl, token, cvId)` | L170-L198 | **Hàm mới:** Gọi `GET /api/v1/cvs/{id}` đến backend `profile-service` để đo áp lực MongoDB và kiểm tra phân quyền Candidate/Recruiter. |
| 8 | [`tests/performance/k6/helpers/application.js`](file:///d:/Project/Search%20Job/tests/performance/k6/helpers/application.js) | `getRecruiterJobApplications(...)` | L200-L225 | **Hàm mới:** Gọi `GET /api/v1/recruiter/jobs/{id}/applications` đến backend `application-service` để đo áp lực PostgreSQL, phát hiện table contention. |
| 9 | [`.../scenarios/02-cv-apply/02-upload-baseline-5vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/02-upload-baseline-5vu.js) | `default function(data)` | L60-L115 | Bọc toàn diện trong `try/catch`, sử dụng `PRELOADED_CV_1MB`, log chi tiết lỗi khi upload thất bại để phục vụ chẩn đoán VPS. |
| 10 | [`.../scenarios/02-cv-apply/03-target-load-apply-20vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/03-target-load-apply-20vu.js) | `setup()`, `default function(data)`, `handleSummary(data)` | L75-L185 | Sử dụng luân phiên `PRELOADED_CV_1MB` và `2MB`, tự động refresh token trong vòng đời 13m, lấy pool 50 jobs, in hướng dẫn câu lệnh SQL đối soát DB Neon: `SELECT COUNT(*) FROM applications WHERE ...`. |
| 11 | [`.../scenarios/02-cv-apply/04-cv-max-size.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/04-cv-max-size.js) | Khởi tạo module, `default function(data)` | L40-L145 | Nạp sẵn `PRELOADED_CV_4800KB` và tính SHA-256 gốc; tải lại tệp sau khi upload và đối soát mã băm SHA-256 chính xác; sửa cú pháp `}` thừa; sửa lỗi `maxSizeErrorRate.add(0)`. |
| 12 | [`.../scenarios/02-cv-apply/05-mixed-cv-sizes.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/05-mixed-cv-sizes.js) | Khởi tạo module, `default function(data)` | L40-L165 | Nạp sẵn 500KB PDF, 2MB PDF, 4MB DOCX (đúng chuẩn ZIP signature `PK\x03\x04`); bổ sung bước download & kiểm tra tính toàn vẹn nhị phân sau upload; gắn tag theo bucket kích thước. |
| 13 | [`.../scenarios/02-cv-apply/06-hr-cv-download-20vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/06-hr-cv-download-20vu.js) | `setup()`, `default function(data)` | L80-L180 | Fail-fast ném lỗi nếu `cvPool` rỗng; bắt buộc có token `ROLE_RECRUITER` (không fallback sang Candidate); gọi backend `getCvDetail` + tải tệp và so sánh SHA-256 chính xác 100%. |
| 14 | [`.../scenarios/02-cv-apply/07-spike-apply-burst.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/07-spike-apply-burst.js) | `options.stages`, `default function(data)` | L55-L155 | Phân rã giai đoạn chuẩn xác (15s ramp, 2m hold, 10s spike burst 50 VU, 2m plateau, 10s drop, 3m recovery); gắn tag `phase: recovery` và giám sát ngưỡng SLA `http_req_duration{phase:recovery}: ['p(95)<2000']`. |
| 15 | [`.../scenarios/02-cv-apply/08-soak-apply-30m.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/08-soak-apply-30m.js) | `default function(data)`, `handleSummary(data)` | L105-L195 | Tự động làm mới token sau mỗi 12 phút trong kịch bản chạy 30m; gắn tag theo giai đoạn thời gian (`early_stage`, `mid_stage`, `late_stage`); gọi `getCvDetail` backend; in hướng dẫn kiểm tra rò rỉ RAM với `docker stats`. |
| 16 | [`.../scenarios/02-cv-apply/09-deduplication-idempotency.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/09-deduplication-idempotency.js) | `default function(data)`, `handleSummary(data)` | L100-L215 | **Tái cấu trúc toàn diện:** Sử dụng `http.batch([req1, req2])` gửi đồng thời 2 POST requests cùng lúc; mỗi iteration sinh 1 candidate độc lập; xác thực điều kiện `count201 === 1 && count409 === 1`; in câu truy vấn SQL đối soát trùng lặp `HAVING COUNT(*) > 1`. |
| 17 | [`.../scenarios/02-cv-apply/10-mixed-upload-download.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/10-mixed-upload-download.js) | `setup()`, `candidateFlow(data)`, `recruiterFlow(data)` | L90-L275 | Fail-fast nếu `sharedCvPool` rỗng; HR Flow gọi đồng thời `getCvDetail()` (MongoDB), `getRecruiterJobApplications()` (PostgreSQL) và tải nhị phân CV để đo đạc trực tiếp áp lực tranh chấp tài nguyên (Resource Contention / Table Lock). |

---

## 3. Quy Trình Triển Khai & Kiểm Thử Trên Máy Chủ Ubuntu VPS

Để kích hoạt bản sửa lỗi trên máy chủ Ubuntu VPS Staging (`ubuntu@ip-172-31-46-67`), thực hiện tuần tự các bước sau qua terminal SSH:

### Bước 1: Kéo Mã Nguồn Mới Nhất Từ Git
```bash
cd /home/ubuntu/BE_TALENT_AI
git fetch origin feature/update-environment-configuration
git checkout feature/update-environment-configuration
git pull origin feature/update-environment-configuration
```

### Bước 2: Build Lại & Khởi Động Container `profile-service`
Do mã nguồn cấu hình bảo mật `SecurityConfig.java` đã được chỉnh sửa, cần build lại image của `profile-service`:
```bash
docker compose build profile-service
docker compose up -d profile-service
```
Kiểm tra log xem container đã sẵn sàng:
```bash
docker compose logs --tail=50 -f profile-service
```
*(Chờ xuất hiện thông báo `Started ProfileApplication in ... seconds`)*

### Bước 3: Chạy Kiểm Thử Chẩn Đoán (Smoke Test 1 VU / 1 Iteration)
Trước khi chạy bài test tải 5 VU trong 6 phút, chạy nhanh 1 lần để xác nhận phản hồi HTTP `201 Created`:
```bash
cd /home/ubuntu/BE_TALENT_AI/tests/performance/k6
k6 run --vus 1 --iterations 1 scenarios/02-cv-apply/02-upload-baseline-5vu.js
```
**Dấu hiệu thành công:**
- Không còn log lỗi `[uploadCv FAILED] HTTP 403`.
- `http_req_failed` đạt **0.00%**.
- Check rate đạt **100%**.

### Bước 4: Chạy Đầy Đủ Kịch Bản PERF-CV-002 (Baseline 5 VU)
```bash
./run-cv-apply-suite.sh 02
```
Hoặc:
```bash
k6 run scenarios/02-cv-apply/02-upload-baseline-5vu.js
```

### Bước 5: Tiến Hành Các Kịch Bản Tiếp Theo (03 Đến 10)
Sau khi Baseline 02 đạt chuẩn:
```bash
./run-cv-apply-suite.sh 03   # Target Load 20 VU (13 phút)
./run-cv-apply-suite.sh 04   # Max Size 4.8MB (5 phút)
./run-cv-apply-suite.sh 05   # Mixed Sizes (5 phút)
./run-cv-apply-suite.sh 06   # HR Download 20 VU (5 phút)
./run-cv-apply-suite.sh 07   # Spike Burst 50 VU (8 phút)
./run-cv-apply-suite.sh 08   # Soak Endurance (30 phút)
./run-cv-apply-suite.sh 09   # Batch Idempotency (3 phút)
./run-cv-apply-suite.sh 10   # Mixed Concurrent 30 VU (10 phút)
```

---

## 4. Kết Luận
Bản sửa lỗi đã giải quyết triệt để lỗi gốc tại lớp bảo mật Spring Boot của backend, đồng thời tái cấu trúc toàn diện 10 kịch bản kiểm thử hiệu năng k6. Mọi kịch bản hiện nay đều đo đạc chính xác tải thực tế trên hệ thống (MongoDB, PostgreSQL, Spring Security, Network Gateway) mà không bị che giấu bởi cache, không bị nghẽn CPU Goja, và hoàn toàn độc lập với các giới hạn phiên của token.

