---
trigger: always_on
---

# TalentAI — Quy tắc thiết kế Backend API tích hợp với Frontend Web

> **Bối cảnh dự án & Kiến trúc:**
> - Repository này là **Backend Microservices** (Spring Boot 3, Java 21, Python/FastAPI/AI, API Gateway, PostgreSQL, MongoDB, Kafka, Milvus...).
> - Backend **giữ nguyên kiến trúc chuẩn Spring Boot Microservices** (Controller, Service, Repository, DTO, GlobalExceptionHandler, Entity). Không thay đổi cấu trúc mã nguồn theo hướng Next.js/Frontend.
> - Tài liệu này là **bộ quy chuẩn hợp đồng kết nối (API Contract & Integration Rules)** giữa Backend và Frontend BFF (`/api/bff/*`), đảm bảo khi FE chuyển cờ `DATA_MODE=real` (trỏ `BACKEND_URL` tới API Gateway) thì hệ thống hoạt động liền mạch 100%.

---

## 1. Nguồn Sự Thật Duy Nhất (Single Source of Truth)

- **`contracts/openapi.yaml`** là hợp đồng API chuẩn giữa FE và BE.
- Mọi endpoint, đường dẫn URL, query parameters, request body và response schema phía Backend phải đồng bộ chính xác với file OpenAPI này.
- **Quy tắc đặt tên JSON:** Frontend sử dụng chuẩn **camelCase** cho các trường JSON (`matchedSkills`, `missingSkills`, `salaryMin`, `createdAt`, `fieldErrors`). Backend Spring Boot (Jackson) phải giữ cấu hình camelCase này.

---

## 2. Bản đồ Endpoint Chuẩn Hóa giữa Microservices và FE

Khi FE gọi qua BFF (`DATA_MODE=real`), các request sẽ được Gateway điều hướng tới các Spring Boot/Python services theo cấu trúc sau:

| Microservice Backend | Endpoint Path | Phương thức | Nghiệp vụ tương ứng |
| :--- | :--- | :---: | :--- |
| **`auth-service`** (Spring Boot) | `/api/v1/auth/register` | `POST` | Đăng ký (chỉ nhận role `candidate` hoặc `recruiter`) |
| | `/api/v1/auth/login` | `POST` | Đăng nhập (trả JWT + profile kèm `roles`) |
| | `/api/v1/auth/logout` | `POST` | Đăng xuất (thu hồi refresh token) |
| | `/api/v1/auth/forgot-password` | `POST` | Yêu cầu mã reset mật khẩu |
| | `/api/v1/auth/reset-password` | `POST` | Đặt lại mật khẩu qua token |
| | `/api/v1/auth/change-password` | `POST` | Đổi mật khẩu khi đã đăng nhập |
| | `/api/v1/me` | `GET` | Lấy thông tin user hiện tại từ JWT |
| | `/api/v1/me/export` | `GET` | Xuất dữ liệu cá nhân (GDPR) |
| | `/api/v1/me` | `DELETE` | Xóa tài khoản vĩnh viễn (GDPR) |
| **`profile-service`** (Spring Boot) | `/api/v1/candidate/profile` | `GET`, `PUT` | Hồ sơ cá nhân ứng viên |
| | `/api/v1/candidate/education` | `GET`, `POST`, `PUT`, `DELETE` | Quản lý học vấn |
| | `/api/v1/candidate/experience` | `GET`, `POST`, `PUT`, `DELETE` | Quản lý kinh nghiệm làm việc |
| | `/api/v1/candidate/skills` | `GET`, `PUT` | Quản lý kỹ năng |
| | `/api/v1/candidate/certificates`| `GET`, `POST`, `DELETE` | Quản lý chứng chỉ |
| | `/api/v1/cvs` | `GET`, `POST` | Upload & danh sách CV (PDF/DOCX, max 5MB) |
| | `/api/v1/cvs/{id}` | `GET`, `DELETE` | Chi tiết & xóa CV |
| | `/api/v1/cvs/{id}/versions` | `GET` | Xem các phiên bản CV |
| | `/api/v1/cvs/{id}/default` | `PATCH` | Đặt làm CV mặc định khi nộp |
| **`job-posting-service`** (Spring Boot)| `/api/v1/jobs` | `GET` | Tìm kiếm, lọc việc làm (SLA BE < 200ms) |
| | `/api/v1/jobs/{id}` | `GET` | Chi tiết việc làm |
| | `/api/v1/saved-jobs` | `GET`, `POST`, `DELETE` | Quản lý việc làm đã lưu |
| | `/api/v1/recruiter/jobs` | `GET`, `POST` | Nhà tuyển dụng quản lý và đăng tin |
| **`application-service`** (Spring Boot)| `/api/v1/applications` | `POST` | Nộp hồ sơ (chặn nộp trùng `ALREADY_APPLIED`) |
| | `/api/v1/applications` | `GET` | Danh sách hồ sơ ứng viên đã nộp |
| | `/api/v1/applications/{id}/withdraw`| `POST` | Rút hồ sơ ứng tuyển |
| | `/api/v1/recruiter/jobs/{id}/applications` | `GET` | Danh sách ứng viên ứng tuyển theo job |
| | `/api/v1/applications/{id}/status` | `PATCH` | Cập nhật trạng thái hồ sơ ứng viên |
| **`ai-matching-service`** (FastAPI/Python)| `/api/v1/cvs/{id}/analysis` | `POST` | Khởi tạo phân tích CV (trả `202 Accepted { taskId }`) |
| | `/api/v1/jobs/{id}/analysis` | `POST` | Khởi tạo phân tích JD (trả `202 Accepted { taskId }`) |
| | `/api/v1/analysis-tasks/{taskId}` | `GET` | Polling trạng thái phân tích (`useAnalysisStatus`) |
| | `/api/v1/matching` | `POST` | Khởi tạo đối sánh CV–JD (`202 Accepted { taskId }`) |
| | `/api/v1/matching/{taskId}` | `GET` | Polling kết quả đối sánh Matching Score |
| | `/api/v1/recommendations` | `GET` | AI gợi ý việc làm phù hợp cho ứng viên |
| **`company-service`** (Spring Boot) | `/api/v1/recruiter/company` | `GET`, `PUT` | Hồ sơ doanh nghiệp |
| | `/api/v1/companies/{id}` | `GET` | Thông tin công ty công khai |
| **`notification-service`** (Spring Boot)| `/api/v1/notifications` | `GET` | Danh sách thông báo |
| | `/api/v1/notifications/{id}/read` | `PATCH` | Đánh dấu thông báo đã đọc |

---

## 3. Mô hình Bất đồng bộ cho AI Tasks (Async Polling Lifecycle)

Để phục vụ hook `useAnalysisStatus` trên FE:

1. **Khởi tạo (`POST`):** Phản hồi **202 Accepted** trong **< 500 ms**.
   ```json
   {
     "taskId": "c4b3f81e-8419-4b68-87bb-7817eb3f1e91",
     "status": "pending"
   }
   ```
2. **Vòng đời trạng thái (Task Status):** `pending` → `processing` → `completed` (hoặc `failed`). Mục tiêu hoàn tất trong **< 5 giây**.
3. **Polling (`GET /api/v1/analysis-tasks/{taskId}` hoặc `/api/v1/matching/{taskId}`):**
   - Khi hoàn tất (`completed`), response `result` phải khớp chính xác các trường sau:
   ```json
   {
     "taskId": "c4b3f81e-8419-4b68-87bb-7817eb3f1e91",
     "status": "completed",
     "result": {
       "score": 86.5,
       "matchedSkills": ["Java", "Spring Boot", "PostgreSQL", "Docker"],
       "missingSkills": ["Apache Kafka", "Kubernetes"],
       "strengths": ["Nền tảng kiến trúc microservices tốt", "Kinh nghiệm với cơ sở dữ liệu quan hệ"],
       "weaknesses": ["Chưa có kinh nghiệm thực tế về Event-driven Architecture"],
       "explanation": "Ứng viên đáp ứng 4/6 kỹ năng yêu cầu chính cho vị trí Backend Developer.",
       "suggestions": ["Nên bổ sung kiến thức về Apache Kafka để nâng cao điểm tương thích."]
     }
   }
   ```
   - Khi lỗi (`failed`):
   ```json
   {
     "taskId": "c4b3f81e-8419-4b68-87bb-7817eb3f1e91",
     "status": "failed",
     "error": {
       "code": "CV_UNREADABLE",
       "message": "Không thể trích xuất văn bản từ file CV đã tải lên"
     }
   }
   ```

---

## 4. Bảng Tra Cứu Mã Lỗi Nghiệp Vụ Chuẩn (Business Error Codes)

Backend Spring Boot (`GlobalExceptionHandler` / custom exceptions) phải trả đúng các mã `code` này để FE ánh xạ ra thông điệp tiếng Việt thân thiện:

| Mã lỗi chuẩn (`code`) | HTTP Status | Mô tả tình huống kích hoạt |
| :--- | :---: | :--- |
| `VALIDATION_FAILED` | `400 Bad Request` | Sai validation input, trả kèm danh sách `fieldErrors` |
| `EMAIL_ALREADY_EXISTS` | `409 Conflict` | Email đăng ký đã tồn tại trong database |
| `INVALID_CREDENTIALS` | `401 Unauthorized` | Sai email hoặc mật khẩu đăng nhập |
| `ACCOUNT_LOCKED` | `403 Forbidden` | Tài khoản bị khóa hoặc recruiter chưa được duyệt |
| `SESSION_EXPIRED` | `401 Unauthorized` | Refresh token hoặc Access token hết hạn |
| `JOB_CLOSED` | `400 Bad Request` | Tin tuyển dụng đã đóng hoặc hết hạn, không nhận hồ sơ |
| `ALREADY_APPLIED` | `409 Conflict` | Ứng viên đã nộp đơn vào vị trí này rồi (chặn nộp trùng) |
| `FILE_TOO_LARGE` | `400 Bad Request` | File CV vượt quá 5 MB |
| `CV_INVALID_FORMAT` | `400 Bad Request` | File tải lên không phải định dạng PDF hoặc DOCX |
| `CV_UNREADABLE` | `422 Unprocessable`| File CV bị lỗi font, hỏng cấu trúc không parse được |
| `JD_INSUFFICIENT` | `422 Unprocessable`| JD thiếu nội dung yêu cầu tối thiểu để chạy matching |
| `AI_ANALYSIS_FAILED` | `500 Internal Error`| Quá trình tính toán vector hoặc AI service gặp sự cố |

### Định dạng Body Lỗi Chuẩn:
```json
{
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "Dữ liệu đầu vào không hợp lệ",
    "timestamp": "2026-10-20T21:05:00Z",
    "fieldErrors": [
      {
        "field": "email",
        "code": "EMAIL_ALREADY_EXISTS",
        "message": "Email này đã được sử dụng"
      }
    ]
  }
}
```

---

## 5. Quy Chuẩn Kiểu Dữ Liệu & Idempotency

1. **Kiểu dữ liệu:**
   - **Tiền tệ:** `Long` hoặc `BigDecimal` nguyên VNĐ (`salaryMin: 15000000`), không format chuỗi.
   - **Thời gian:** Chuỗi ISO-8601 UTC (`Instant` trong Java: `2026-10-20T21:05:00Z`).
   - **Điểm số AI:** `Double` hoặc `Float` từ `0.0` đến `100.0`.
2. **Idempotency & Retry từ FE BFF:**
   - FE BFF chỉ tự động retry tối đa 3 lần cho các request **`GET`** an toàn khi gặp sự cố mạng hoặc timeout.
   - FE **không bao giờ tự retry** các request `POST`, `PATCH`, `DELETE`.
   - Backend phải bảo đảm các endpoint `GET` hoàn toàn **idempotent** (không sinh side-effect ghi DB).
   - Với các hành động như nộp đơn (`POST /api/v1/applications`), backend phải có cơ chế kiểm tra trùng lặp để bảo vệ ứng viên.
