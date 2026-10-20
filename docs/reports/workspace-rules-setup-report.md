# BÁO CÁO CẬP NHẬT: ĐỒNG BỘ NGUYÊN TẮC CONTRACT-FIRST VÀ KẾT NỐI API VỚI FRONTEND

**Dự án:** TalentAI Platform — Backend Microservices (Spring Boot 3, Java 21)  
**Nội dung:** Tích hợp bộ luật dữ liệu: Contract-First & Mock/Real Mode từ Frontend vào chuẩn thiết kế Backend API  
**Thời gian:** 20/10/2026  

---

## 1. Tóm tắt định hướng kiến trúc

- **Giữ vững kiến trúc Backend:** Toàn bộ backend tiếp tục tuân thủ kiến trúc phân lớp chuẩn của **Spring Boot Microservices** (Controller, Service, Repository, DTO, Entity, Exception Handler). Không thay đổi cấu trúc mã nguồn theo hướng Next.js.
- **Mục tiêu kết nối:** Khi phía Frontend bật `DATA_MODE=real` và trỏ `BACKEND_URL` đến API Gateway của backend, toàn bộ API phải khớp 100% về:
  1. URL Path & HTTP Methods.
  2. Naming convention (JSON camelCase).
  3. Cấu trúc Response Task AI bất đồng bộ (`status`, `result` với `score`, `matchedSkills`, `missingSkills`, `strengths`, `weaknesses`, `explanation`, `suggestions`).
  4. Bảng mã lỗi chuẩn (`VALIDATION_FAILED`, `EMAIL_ALREADY_EXISTS`, `INVALID_CREDENTIALS`, `ACCOUNT_LOCKED`, `ALREADY_APPLIED`, `JOB_CLOSED`, `CV_UNREADABLE`, `JD_INSUFFICIENT`, `AI_ANALYSIS_FAILED`).
  5. Tính Idempotency cho các request GET.

---

## 2. Vị trí file lưu trữ

- Quy tắc thiết kế Backend API: [.agents/rules/talent-ai-overview.md](file:///d:/Project/Search%20Job/.agents/rules/talent-ai-overview.md)
- Báo cáo theo dõi: [docs/reports/workspace-rules-setup-report.md](file:///d:/Project/Search%20Job/docs/reports/workspace-rules-setup-report.md)
