# TalentAI — Bộ Kịch Bản Kiểm Thử Hiệu Năng k6 (Performance Test Suite)

> **Dự án:** TalentAI Platform  
> **Người phụ trách kiểm thử:** Nguyễn Anh Quân  
> **Công cụ thực thi:** [k6](https://k6.io/) (Grafana k6 v0.47.0 trở lên)  
> **Phạm vi:** 20 ca kiểm thử hiệu năng thuộc 2 hạng mục chính:
> - **Hạng mục 1:** Tìm kiếm việc làm (`PERF-SEARCH-001` → `PERF-SEARCH-010`)
> - **Hạng mục 2:** Xử lý / Đánh giá CV (`PERF-CV-001` → `PERF-CV-010`)

---

## 1. Cấu Trúc Thư Mục Bộ Test k6

```text
tests/performance/k6/
├── config/
│   ├── env.js                     # Cấu hình biến môi trường (BASE_URL, credentials...)
│   └── thresholds.js              # Ngưỡng SLO chuẩn hóa (p95 < 2000ms, error < 1%...)
├── data/
│   ├── keywords.js                # Dataset từ khóa ES module (highResults, noResults: zzNoJob987...)
│   ├── generate-synthetic-cv.js   # Script sinh file CV giả lập
│   └── synthetic-cvs/             # Bộ file CV PDF giả lập theo các mức dung lượng:
│       ├── cv-small-200kb.pdf     # File 200 KB
│       ├── cv-medium-1mb.pdf      # File 1 MB
│       └── cv-large-4800kb.pdf    # File 4.8 MB (sát giới hạn 5MB)
├── helpers/
│   ├── auth.js                    # Tự động đăng nhập lấy Bearer JWT Token
│   ├── cv-upload.js               # Helper upload multipart/form-data & tạo synthetic bytes
│   ├── polling.js                 # Helper polling Async Task (/api/v1/analysis-tasks/{id})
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
│   └── 02-cv-processing/          # HẠNG MỤC 2: 10 ca kiểm thử Xử lý / Đánh giá CV
│       ├── 11-smoke-single-cv.js
│       ├── 12-baseline-5vu.js
│       ├── 13-target-load-20vu.js
│       ├── 14-cv-near-limit-5mb.js
│       ├── 15-cv-mixed-sizes.js
│       ├── 16-queue-spike.js
│       ├── 17-worker-soak.js
│       ├── 18-slow-ai-provider.js
│       ├── 19-ai-rate-limit-429.js
│       └── 20-concurrency-isolation.js
└── README.md
```

---

## 2. Bảng Danh Mục 20 Ca Kiểm Thử Chi Tiết

### A. Hạng mục 1: Hiệu năng - Tìm kiếm việc làm (10 ca)

| Mã kịch bản | Tên kịch bản | VU & Thời gian | Quy trình chính | SLO Kỳ vọng (Đề xuất) | Ghi chú & Điều kiện |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **`PERF-SEARCH-001`** | Smoke 1 VU | 1 VU (2m + 1m warmup) | 1. Warm-up 1 phút; 2. Chạy 1 VU trong 2 phút, think time 1s; 3. Kiểm tra status/body; 4. Xuất summary. | p95 < 2000ms, lỗi < 1% | Seed 10.000 tin; không tính warm-up. |
| **`PERF-SEARCH-002`** | Baseline 10 VU | 10 VU (7m total) | 1. Ramp 0→10 VU trong 1m; 2. Giữ 5m; 3. Ramp-down 1m; 4. Ghi p50/p95/p99, RPS, lỗi, CPU/RAM. | Steady state: p95 < 2000ms, lỗi < 1% | Think time 1s; đo lường baseline chuẩn. |
| **`PERF-SEARCH-003`** | Tải mục tiêu 50 VU | 50 VU (14m total) | 1. Ramp 0→50 trong 2m; 2. Giữ 10m; 3. Ramp-down 2m; 4. Phân tích từng loại query. | Steady state p95 < 2000ms, lỗi < 1% | Query mix: 60% từ khóa, 30% lọc, 10% kết hợp. |
| **`PERF-SEARCH-004`** | Stress đến điểm gãy | 50→100→200 VU (20m) | 1. Tăng 50→100→200 VU (mỗi mức 5m); 2. Dừng khi lỗi > 10% trong 1m; 3. Hạ về 10 VU trong 5m. | Tìm mức vi phạm SLO; trả lỗi có kiểm soát; phục hồi sau hạ tải | Theo dõi sát CPU/RAM; không ép 200 VU phải đạt SLO. |
| **`PERF-SEARCH-005`** | Spike đột ngột | 10→100→10 VU (9m) | 1. Giữ 10 VU 2m; 2. Tăng 100 VU trong 10s; 3. Giữ 2m; 4. Về 10 VU 5m. | Không crash; sau hạ tải p95 < 2000ms, lỗi < 1% | Giám sát Connection pool DB và hàng đợi. |
| **`PERF-SEARCH-006`** | Soak 30 phút | 30 VU (30m) | 1. Warm-up; 2. Giữ 30 VU 30m; 3. Lấy RAM/CPU/Connection mỗi phút; 4. So sánh đầu/cuối. | Không tăng RAM/Connection liên tục; p95 < 2000ms | Phát hiện rò rỉ bộ nhớ (Memory Leak). |
| **`PERF-SEARCH-007`** | Query nhiều kết quả | 30 VU (5m) | 1. Dùng từ khóa khớp >= 5.000 / 10.000 tin; 2. Chạy 30 VU 5m với size=20. | Phân trang đúng; p95 < 2000ms, lỗi < 1%; không trả hết dataset | Kiểm tra hiệu quả index database. |
| **`PERF-SEARCH-008`** | Query không có kết quả | 30 VU (5m) | 1. Chạy 30 VU 5m với từ khóa `zzNoJob987`; 2. Assert danh sách rỗng và total=0. | Trả 200 với mảng rỗng; p95 < 2000ms, lỗi < 1% | Không coi empty result là lỗi hệ thống. |
| **`PERF-SEARCH-009`** | Tải phân trang sâu | 30 VU (5m) | 1. Với 10.000 tin, chọn trang đầu/giữa/sâu (0, 50, 100, 200, 249); 2. Chạy 30 VU luân phiên. | Không trùng/mất tin; p95 theo từng tag đạt SLO; không 500 | Cố định sort `id,asc`; không thêm/xóa tin. |
| **`PERF-SEARCH-010`** | Cache lạnh & Cache ấm | 10 VU (5m total) | 1. Làm lạnh cache (query unique); 2. Chạy 10 VU 2.5m; 3. Lặp lại query khi cache ấm 2.5m; 4. So sánh. | Cả hai trả đúng tin; Warm p95 < 200ms, Cold p95 < 2000ms | Đo hiệu quả của Redis caching. |

---

### B. Hạng mục 2: Hiệu năng - Xử lý / Đánh giá CV (10 ca)

| Mã kịch bản | Tên kịch bản | VU & Thời gian | Quy trình chính | SLO Kỳ vọng (Đề xuất) | Ghi chú & Điều kiện |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **`PERF-CV-001`** | Smoke 1 CV | 1 VU (1 iter) | 1. Upload CV 1MB; 2. Gửi yêu cầu phân tích; 3. Poll đến trạng thái cuối; 4. Đo submit & E2E. | Submit p95 < 2000ms; Hoàn tất p95 < 30s | Không coi 202 là hoàn tất; đúng schema kết quả. |
| **`PERF-CV-002`** | Baseline 5 VU | 5 VU (5m) | 1. 5 tài khoản khác nhau; 2. Mỗi VU gửi 1 CV rồi chờ xong trước vòng tiếp; 3. Chạy 5m. | Tỷ lệ lỗi < 1%; Hoàn tất p95 < 30s | Think time 2s; kiểm soát hạn mức AI. |
| **`PERF-CV-003`** | Tải mục tiêu 20 VU | 20 VU (14m total) | 1. Ramp 0→20 VU trong 2m; 2. Giữ 10m; 3. Đo queue wait, processing, end-to-end riêng. | Tác vụ lỗi < 1%; Hoàn tất p95 < 30s | Mỗi VU chờ xong mới gửi tiếp; không bỏ mất job. |
| **`PERF-CV-004`** | CV sát giới hạn 5MB | 5 VU (5m) | 1. Dùng PDF dung lượng 4.8MB (sát 5MB); 2. Chạy 5 VU 5m; 3. Theo dõi upload time, RAM. | Không tràn RAM; upload không bị 400/413; đạt SLO tệp lớn | File PDF ~4.8MB (synthetic); theo dõi heap memory. |
| **`PERF-CV-005`** | Trộn kích thước CV | 10 VU (10m) | 1. Trộn tỉ lệ 60% 1MB, 30% 3MB, 10% 4.8MB; 2. Chạy 10 VU trong 10m. | Không starvation tệp nhỏ; lỗi < 1%; đo p95 theo kích thước | Tag từng nhóm kích thước; dữ liệu synthetic. |
| **`PERF-CV-006`** | Spike hàng đợi | 30 VU (Burst 10s) | 1. Gửi burst 30 yêu cầu trong 10s; 2. Dừng gửi mới; 3. Theo dõi đến khi queue rỗng. | Mỗi job có trạng thái cuối; không mất/trùng job; queue drain < 60s | Kiểm tra khả năng chịu tải hàng đợi Kafka. |
| **`PERF-CV-007`** | Soak worker | 5 VU (30m) | 1. Giữ 5 VU trong 30m; 2. Theo dõi RAM, worker restart, file tạm; 3. Chờ queue xong. | Không rò rỉ RAM; không worker crash; kết quả truy xuất được | Kiểm tra thư mục `/tmp` và tiến trình worker. |
| **`PERF-CV-008`** | Nhà cung cấp AI chậm | 5 VU (5m) | 1. Stub AI delay 10s/30s theo nhóm; 2. Chạy 5 VU 5m; 3. Đo timeout/retry và trạng thái job. | Timeout có kiểm soát; retry hữu hạn; không giữ request vô hạn | Resilience test (dùng stub để tiêm delay). |
| **`PERF-CV-009`** | AI trả 429/503 | 5 VU (5m) | 1. Stub 20% response AI = 429/503; 2. Chạy 5 VU 5m; 3. Khôi phục stub; 4. Theo dõi queue. | Retry/backoff theo chính sách; không retry storm; phục hồi tốt | Tiêm 20% lỗi nhân tạo (không áp ngưỡng lỗi < 1%). |
| **`PERF-CV-010`** | Cách ly dữ liệu đồng thời | 10 VU (1 iter) | 1. Chuẩn bị 10 user và 10 CV có marker riêng; 2. Gửi đồng thời; 3. Lấy kết quả theo user. | **100% kết quả thuộc đúng user/CV**; sai 1 trường hợp là FAIL | Tuyệt đối không lộ/trộn dữ liệu chéo giữa các ứng viên. |

---

## 3. Hướng Dẫn Cài Đặt & Chạy Kịch Bản

### 3.1. Cài đặt k6
- **Ubuntu/Debian:**
  ```bash
  sudo gpg -k
  sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69
  echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" | sudo tee /etc/apt/sources.list.d/k6.list
  sudo apt-get update && sudo apt-get install k6
  ```
- **Windows (PowerShell / Winget):**
  ```powershell
  winget install k6 --source winget
  # hoặc dùng Chocolatey:
  choco install k6
  ```

---

### 3.2. Chạy k6 trỏ vào môi trường Staging (AWS EC2)

Mặc định các kịch bản trỏ về `http://localhost:3000`. Khi chạy trên môi trường **Staging (AWS EC2)**, bạn chỉ cần truyền cờ `--env BASE_URL`:

```bash
# Ví dụ chạy Smoke Test Tìm kiếm việc làm trên Staging:
k6 run --env BASE_URL=http://<IP-PUBLIC-EC2>:3000 scenarios/01-job-search/01-smoke-1vu.js

# Chạy Tải mục tiêu 50 VU:
k6 run --env BASE_URL=http://<IP-PUBLIC-EC2>:3000 scenarios/01-job-search/03-target-load-50vu.js

# Chạy test Upload CV với tài khoản chỉ định:
k6 run --env BASE_URL=http://<IP-PUBLIC-EC2>:3000 \
       --env AUTH_EMAIL=candidate_test@talentai.vn \
       --env AUTH_PASSWORD=YourPassword123 \
       scenarios/02-cv-processing/11-smoke-single-cv.js
```

---

## 4. Mẫu Ghi Kết Quả Vào Tab "Kiểm thử hiệu năng"

Sau khi hoàn thành mỗi kịch bản, k6 sẽ in ra bảng tổng kết. Bạn lấy các chỉ số sau để điền vào Google Sheets:

| Mã kịch bản | Ngày test | Trạng thái | p50 (ms) | p95 (ms) | p99 (ms) | Tỷ lệ lỗi (%) | Mức tiêu thụ CPU/RAM | Ghi chú chi tiết |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`PERF-SEARCH-001`** | 08/11/2026 | **PASS** | 48ms | 92ms | 135ms | 0.0% | CPU: 6%, RAM: 220MB | Đạt SLO (<2000ms), dữ liệu phân trang chuẩn. |
| **`PERF-SEARCH-003`** | 08/11/2026 | **PASS** | 110ms | 240ms | 380ms | 0.0% | CPU: 32%, RAM: 380MB | Tải 50 VU steady state, p95 đạt chuẩn. |
| **`PERF-CV-001`** | 08/11/2026 | **PASS** | Submit: 180ms | Submit: 350ms | E2E: 4.2s | 0.0% | CPU: 18%, RAM: 410MB | Luồng upload -> trigger -> poll hoàn tất < 5s. |
| **`PERF-CV-010`** | 08/11/2026 | **PASS** | - | - | - | 0.0% | CPU: 22%, RAM: 440MB | 10/10 user cách ly dữ liệu tuyệt đối (100%). |

