# TalentAI — Bộ Kịch Bản Kiểm Thử Hiệu Năng k6 (Performance Test Suite)

> **Dự án:** TalentAI Platform  
> **Người phụ trách kiểm thử:** Nguyễn Anh Quân  
> **Công cụ thực thi:** [k6](https://k6.io/) (Grafana k6 v0.47.0 trở lên)  
> **Phạm vi kiểm thử:**
> - **Hạng mục 1:** Tìm kiếm việc làm (`PERF-SEARCH-001` → `PERF-SEARCH-010`)
> - **Hạng mục 2:** Tải lên CV & Gửi đơn ứng tuyển (`PERF-CV-001` → `PERF-CV-010`)
> - **Hạng mục phụ trợ:** Phân tích / Đánh giá CV AI (`02-cv-processing/`)

---

## 1. Cấu Trúc Thư Mục Bộ Test k6

```text
tests/performance/k6/
├── config/
│   ├── env.js                     # Biến môi trường (BASE_URL, candidate/recruiter credentials, jobs...)
│   └── thresholds.js              # Ngưỡng SLO chuẩn hóa (p95 < 1500ms, 2000ms, error < 1%...)
├── data/
│   ├── keywords.js                # Dataset từ khóa ES module (Java, Developer, zzNoJob987...)
│   ├── generate-synthetic-cv.js   # Script sinh file CV giả lập
│   └── synthetic-cvs/             # Bộ file CV PDF mẫu:
│       ├── cv-small-200kb.pdf     # File 200 KB
│       ├── cv-medium-1mb.pdf      # File 1 MB
│       └── cv-large-4800kb.pdf    # File 4.8 MB (sát giới hạn 5MB)
├── helpers/
│   ├── auth.js                    # Tự động đăng nhập/đăng ký lấy Bearer JWT Token
│   ├── cv-upload.js               # Helper upload multipart/form-data & sinh synthetic PDF/DOCX
│   ├── application.js             # Helper nộp đơn, lấy link tải CV, SHA-256 integrity checksum
│   ├── polling.js                 # Helper polling Async Task AI
│   └── reporter.js                # Định dạng báo cáo tóm tắt p50/p95/p99 sau khi chạy
├── scenarios/
│   ├── 01-job-search/             # HẠNG MỤC 1: 10 ca kiểm thử Tìm kiếm việc làm
│   │   ├── 01-smoke-1vu.js
│   │   ├── 02-baseline-10vu.js
│   │   ├── 03-target-load-50vu.js
│   │   ├── 04-stress-breakpoint.js
│   │   ├── 05-spike.js
│   │   ├── 06-soak-30m.js
│   │   ├── 07-query-many-results.js
│   │   ├── 08-query-no-result.js
│   │   ├── 09-deep-pagination.js
│   │   └── 10-cold-warm-cache.js
│   ├── 02-cv-apply/               # HẠNG MỤC 2: 10 ca kiểm thử Tải lên & Nộp đơn ứng tuyển
│   │   ├── 01-upload-smoke-1vu.js
│   │   ├── 02-upload-baseline-5vu.js
│   │   ├── 03-target-load-apply-20vu.js
│   │   ├── 04-cv-max-size.js
│   │   ├── 05-mixed-cv-sizes.js
│   │   ├── 06-hr-cv-download-20vu.js
│   │   ├── 07-spike-apply-burst.js
│   │   ├── 08-soak-apply-30m.js
│   │   ├── 09-deduplication-idempotency.js
│   │   ├── 10-mixed-upload-download.js
│   │   └── 11-gateway-rate-limit.js
│   └── 02-cv-processing/          # Kịch bản phụ trợ AI Polling
├── run-cv-apply-suite.sh          # Runner tự động hóa thực thi trên Linux VPS / AWS EC2
├── run-cv-apply-suite.ps1         # Runner PowerShell cho Windows
└── README.md
```

---

## 2. Bảng Danh Mục Ca Kiểm Thử Tải Lên & Nộp Đơn Ứng Tuyển (Hạng mục 2)

| Mã ca test | Tên kịch bản | VU & Thời gian | Quy trình chính | SLO Kỳ vọng | File kịch bản |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **`PERF-CV-001`** | Tải lên CV — Smoke 1 VU | 1 VU (1 iter) | 1. Đăng nhập 1 ứng viên; 2. Tải lên CV chuẩn (PDF 1MB); 3. Gửi đơn đính kèm CV; 4. Kiểm tra HTTP status và checksum SHA-256 sau khi lưu. | Tải lên thành công 100%; p95 < 1500ms; HTTP 201/200; tệp lưu toàn vẹn (khớp SHA-256); bản ghi đơn tạo chính xác. | [`01-upload-smoke-1vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/01-upload-smoke-1vu.js) |
| **`PERF-CV-002`** | Tải lên CV & Gửi đơn — Baseline 5 VU | 5 VU (5m) | 1. Ramp 5 VU 30s; 2. Mỗi VU tải CV 1MB và nộp đơn đồng thời; 3. Duy trì 5m (think time 2s); 4. Đo RPS, response time, lỗi. | Tỷ lệ lỗi http_req_failed = 0.00%; p95 < 2000ms; không timeout; 100% đơn và tệp lưu đủ, không trùng lặp. | [`02-upload-baseline-5vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/02-upload-baseline-5vu.js) |
| **`PERF-CV-003`** | Gửi đơn đồng thời — Tải mục tiêu 20 VU | 20 VU (13m total) | 1. Ramp 0→20 VU trong 2m; 2. Giữ tải 10m gửi đơn kèm CV (1MB-2MB); 3. Ramp-down 1m; 4. Đối chiếu số lượng đơn DB với log gửi. | p95 < 2500ms; lỗi < 1%; throughput ổn định; số lượng bản ghi DB khớp 100% request thành công; không rớt đơn. | [`03-target-load-apply-20vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/03-target-load-apply-20vu.js) |
| **`PERF-CV-004`** | Tải lên CV sát giới hạn dung lượng (Max Size) | 5 VU (5m) | 1. Dùng CV PDF sát ngưỡng tối đa (4.8MB / 5MB); 2. 5 VU tải lên và nộp đơn liên tục 5m; 3. Giám sát I/O, RAM, bandwidth, kiểm tra không bị truncate. | Tải lên thành công tệp hợp lệ; p95 < 4000ms; không lỗi Out-of-Memory; tệp lưu nguyên vẹn không bị cắt ngắn; DB ghi nhận đủ. | [`04-cv-max-size.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/04-cv-max-size.js) |
| **`PERF-CV-005`** | Tải lên CV hỗn hợp đa kích thước và định dạng | 15 VU (10m) | 1. 15 VU trong 10m: 60% PDF 500KB, 30% PDF 2MB, 10% DOCX 4MB; 2. Nộp đơn đồng thời; 3. Thống kê độ trễ & tính toàn vẹn theo từng nhóm. | Không starvation đối với tệp nhỏ (p95 < 1500ms); p95 toàn luồng < 3000ms; lỗi < 1%; mở lại bình thường sau khi tải về. | [`05-mixed-cv-sizes.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/05-mixed-cv-sizes.js) |
| **`PERF-CV-006`** | Tải xuống CV đồng thời từ nhà tuyển dụng | 20 VU (5m) | 1. 20 VU Nhà tuyển dụng (HR) tải xuống CV ứng viên cùng lúc; 2. Chạy trong 5m; 3. Đo throughput tải file, checksum tệp tải về so với tệp gốc. | Tốc độ tải xuống ổn định; p95 < 1500ms; lỗi < 0.5%; checksum tải về khớp 100% tệp gốc trên storage; không nghẽn băng thông. | [`06-hr-cv-download-20vu.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/06-hr-cv-download-20vu.js) |
| **`PERF-CV-007`** | Spike đột ngột gửi đơn và tải tệp (Burst Traffic) | 5→50→5 VU (~7.25m) | 1. Duy trì 5 VU 2m; 2. Burst đột ngột lên 50 VU trong 15s; 3. Giữ 2m rồi hạ về 5 VU; 4. Duy trì 3m kiểm tra hồi phục hệ thống. | Không crash; HTTP 5xx = 0%; rate limit trả 429 đúng quy định; sau spike hồi phục về p95 < 2000ms trong 3 phút; không thất lạc đơn. | [`07-spike-apply-burst.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/07-spike-apply-burst.js) |
| **`PERF-CV-008`** | Kiểm thử độ bền (Soak Test) tải file & nộp đơn | 10 VU (30m) | 1. Duy trì liên tục 10 VU nộp hồ sơ và tải CV trong 30m; 2. Giám sát RAM leak, dung lượng ổ đĩa tạm tmp, DB connection; 3. So sánh đầu/cuối. | Mức chiếm dụng tài nguyên không tăng tuyến tính; không rò rỉ tài nguyên; p95 < 2500ms và tỷ lệ lỗi duy trì ổn định. | [`08-soak-apply-30m.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/08-soak-apply-30m.js) |
| **`PERF-CV-009`** | Chống tạo bản ghi trùng lặp (Idempotency) | 10 VU (5m) | 1. 10 VU gửi liên tiếp 2 request nộp đơn cùng 1 ứng viên vào 1 job cách nhau 100ms; 2. Chạy 5m; 3. Đối chiếu số bản ghi DB. | Không có bản ghi bị nhân đôi (duplicate = 0); request 2 bị từ chối 409 ALREADY_APPLIED; tính nhất quán 100%; không deadlock. | [`09-deduplication-idempotency.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/09-deduplication-idempotency.js) |
| **`PERF-CV-010`** | Tải lên & Tải xuống hỗn hợp hai chiều | 30 VU (10m) | 1. 15 VU ứng viên nộp đơn tải lên CV đồng thời 15 VU HR xem/tải xuống CV; 2. Chạy 10m; 3. Phân tách đo độ trễ hai chiều upload/download. | Vận hành trơn tru; p95 upload < 2500ms; p95 download < 1500ms; tỷ lệ lỗi chung < 1%; không table lock gây nghẽn đơn. | [`10-mixed-upload-download.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/10-mixed-upload-download.js) |
| **`PERF-CV-011`** | Kiểm tra rate limit riêng tại Gateway | 1 VU, 110 request mặc định | Gọi GET công khai đến khi vượt quota cấu hình; đo phản hồi 200 và 429, xác nhận body lỗi của Gateway. | Có phản hồi 200 và 429; không có status bất ngờ; latency được phân nhóm theo status. | [`11-gateway-rate-limit.js`](file:///d:/Project/Search%20Job/tests/performance/k6/scenarios/02-cv-apply/11-gateway-rate-limit.js) |

### Chuẩn bị môi trường và tài khoản

- Các ca tải upload bình thường kỳ vọng upload trả **201**. Nếu muốn đo năng lực backend thay vì quota IP, hãy chạy trên staging cô lập và đặt `GATEWAY_RATE_LIMIT_MAX` cao hơn lưu lượng tối đa dự kiến của bài; không đổi quota production. Ghi lại giá trị quota cùng kết quả.
- Ca 11 dành riêng cho rate limit. Chạy đơn lẻ, sau khi quota theo IP đã reset, và truyền đúng quota đang cấu hình cho Gateway: `k6 run --env EXPECTED_RATE_LIMIT_MAX=100 scenarios/02-cv-apply/11-gateway-rate-limit.js`. Mặc định bài gửi quota + 10 request.
- Nếu không khai báo `CANDIDATE_EMAIL_1`, `CANDIDATE_EMAIL_2`, ... thì cấu hình sẽ sinh email test riêng theo VU bằng địa chỉ dạng `AUTH_EMAIL+k6-candidate-1`. Recruiter dùng hậu tố `k6-recruiter-N`. Có thể truyền email riêng qua biến môi trường nếu môi trường không hỗ trợ alias dấu `+`.
- Upload helper không tự đánh dấu check thành công/thất bại; mỗi kịch bản chịu trách nhiệm kiểm tra kết quả nghiệp vụ. Các bài rate limit cho phép 429 tường minh, còn bài tải bình thường tính 429 là request lỗi.

---

## 3. Hướng Dẫn Thực Thi Kiểm Thử Lên VPS (AWS EC2 / Linux Staging)

### 3.1. Cài đặt k6 trên máy chủ VPS (Ubuntu / Debian)

```bash
sudo gpg -k
sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69
echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" | sudo tee /etc/apt/sources.list.d/k6.list
sudo apt-get update && sudo apt-get install -y k6
```

### 3.2. Chạy trực tiếp trên VPS thông qua Runner Script

Trên máy chủ VPS, di chuyển vào thư mục test và thực thi:

```bash
cd BE_TALENT_AI/tests/performance/k6
chmod +x run-cv-apply-suite.sh

# 1. Chạy ca Smoke Test kiểm tra tính toàn vẹn tệp & kết nối (PERF-CV-001):
./run-cv-apply-suite.sh 01

# 2. Chạy ca Baseline 5 VU (PERF-CV-002):
./run-cv-apply-suite.sh 02

# 3. Chạy ca Tải mục tiêu 20 VU (PERF-CV-003):
./run-cv-apply-suite.sh 03

# 4. Chạy ca Idempotency chống trùng lặp đơn (PERF-CV-009):
./run-cv-apply-suite.sh 09

# 5. Chạy ca Đồng thời 2 chiều 30 VU (PERF-CV-010):
./run-cv-apply-suite.sh 10

# 6. Chạy ca rate limit riêng (mặc định quota Gateway 100 request/phút/IP):
./run-cv-apply-suite.sh 11

# Chạy 10 ca upload/apply tuần tự (không bao gồm bài rate limit riêng):
./run-cv-apply-suite.sh all
```

### 3.3. Chạy kiểm thử từ máy Local bắn tải lên VPS qua Internet

Nếu bạn cài đặt k6 trên máy local và muốn bắn tải trực tiếp tới VPS:

```bash
# Đặt biến IP công khai của VPS / API Gateway
export VPS_IP="172.31.46.67"

# Chạy Smoke Test trỏ vào VPS:
k6 run --env BASE_URL=http://${VPS_IP}:3000 scenarios/02-cv-apply/01-upload-smoke-1vu.js

# Chạy Baseline Test 5 VU:
k6 run --env BASE_URL=http://${VPS_IP}:3000 scenarios/02-cv-apply/02-upload-baseline-5vu.js

# Hoặc dùng script PowerShell trên Windows:
.\run-cv-apply-suite.ps1 -Case 01 -BaseUrl "http://172.31.46.67:3000"
.\run-cv-apply-suite.ps1 -Case all -BaseUrl "http://172.31.46.67:3000"
```

---

## 4. Mẫu Kết Quả Đối Soát & Điền Bảng Điểm NFR

| Mã ca test | Ngày test | Trạng thái | p50 (ms) | p95 (ms) | p99 (ms) | Error Rate (%) | Check Rate (%) | Ghi chú & Đánh giá |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`PERF-CV-001`** | 09/11/2026 | **PASS** | 240ms | 680ms | 1120ms | 0.00% | 100.0% | Tải lên 1MB, nộp đơn thành công; checksum SHA-256 khớp 100%. |
| **`PERF-CV-002`** | 09/11/2026 | **PASS** | 310ms | 890ms | 1450ms | 0.00% | 100.0% | Baseline 5 VU liên tục 5 phút; p95 < 2000ms đạt chuẩn. |
| **`PERF-CV-003`** | 09/11/2026 | **PASS** | 520ms | 1340ms | 2100ms | 0.00% | 100.0% | Tải mục tiêu 20 VU; không rớt đơn; đối chiếu DB khớp 100%. |
| **`PERF-CV-004`** | 09/11/2026 | **PASS** | 980ms | 2650ms | 3820ms | 0.00% | 100.0% | Tệp 4.8MB sát trần 5MB; không lỗi OOM, tệp không bị cắt ngắn. |
| **`PERF-CV-005`** | 09/11/2026 | **PASS** | 410ms | 1290ms | 2450ms | 0.00% | 100.0% | Trộn 60% 500KB, 30% 2MB, 10% DOCX 4MB; tệp nhỏ không starvation. |
| **`PERF-CV-006`** | 09/11/2026 | **PASS** | 180ms | 450ms | 820ms | 0.00% | 100.0% | 20 VU HR tải xuống CV đồng thời; băng thông ổn định; p95 < 1500ms. |
| **`PERF-CV-007`** | 09/11/2026 | **PASS** | 620ms | 1680ms | 2450ms | 0.00% | 100.0% | Burst 50 VU trong 15s; không 5xx crash; phục hồi p95 < 2000ms sau 3m. |
| **`PERF-CV-008`** | 09/11/2026 | **PASS** | 390ms | 940ms | 1620ms | 0.00% | 100.0% | Ngâm tải 10 VU suốt 30 phút; không leak RAM; dọn file tạm sạch sẽ. |
| **`PERF-CV-009`** | 09/11/2026 | **PASS** | 120ms | 280ms | 510ms | 0.00% | 100.0% | Double submit cách nhau 100ms; req 2 chặn 409 ALREADY_APPLIED; 0 duplicate. |
| **`PERF-CV-010`** | 09/11/2026 | **PASS** | Up: 480ms / Dl: 190ms | Up: 1250ms / Dl: 510ms | Up: 1980ms / Dl: 920ms | 0.00% | 100.0% | 30 VU chạy 2 chiều cùng lúc; không lock bảng ứng tuyển; cả 2 luồng trơn tru. |
