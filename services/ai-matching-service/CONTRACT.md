# Matching Service — API contract (draft)

Matching Service sở hữu yêu cầu chấm, kết quả khớp và ranking. Application Service sở hữu đơn ứng tuyển và snapshot CV/job. Điểm từ AI server là đầu vào cần kiểm tra, không phải contract công khai.

## 1. Ứng viên xem trước mức độ phù hợp

`POST /api/v1/matching/previews` — chỉ ứng viên sở hữu `cvId` được gọi.

- Request: `{ "cvId": "uuid", "jobId": "uuid" }`
- Response `200`: trả `matchId`, `status: SCORED` và các trường kết quả chấm của AI; nếu AI không trả kết quả, trả `status: FAILED` và `errorCode: AI_UNAVAILABLE`.
- Đọc kết quả: `GET /api/v1/matching/previews/{matchId}`; chỉ chủ sở hữu được xem.
- Preview chấm đồng bộ trong request; kết quả gắn với hash file CV, version job hiện tại và version model. Cùng đầu vào thì dùng lại kết quả đã có; không dùng preview cho ranking đơn ứng tuyển.
- Khóa chính: `matchId`; lưu thêm `candidateId`, `cvId`, `jobId`, phiên bản đầu vào và `modelVersion`.

## 2. Recruiter tạo ranking cho một job

`POST /api/v1/matching/ranking-tasks` — recruiter phải có quyền xem đơn của `jobId`.

- Request: `{ "jobId": "uuid" }`
- Response `202`: `{ "taskId": "uuid", "jobId": "uuid", "status": "PENDING" }`
- Tiến độ và kết quả: `GET /api/v1/matching/ranking-tasks/{taskId}` trả `status`, `total`, `scored`, `failed` và mảng `results` theo từng đơn ứng tuyển. Mỗi phần tử có `applicationId`, trạng thái và dữ liệu chấm theo JSON AI; bỏ `cv_summary`, `jd_summary`.
- Kết quả: `GET /api/v1/matching/jobs/{jobId}/ranking?page=0&size=20` trả danh sách theo điểm giảm dần, phân trang; kiểm tra quyền ở mỗi lần đọc.
- Mỗi điểm gắn với `applicationId`, bản sao CV của đơn ứng tuyển, `jobVersion` hiện tại và `modelVersion`; không ghi đè điểm preview.

Ví dụ response của API tiến độ và kết quả:

```json
{
  "taskId": "uuid",
  "jobId": "uuid",
  "status": "PARTIAL",
  "total": 20,
  "scored": 18,
  "failed": 2,
  "results": [
    {
      "applicationId": "uuid",
      "status": "SCORED",
      "score": 60,
      "semantic_score": 38.5,
      "skill_score": 100.0,
      "matched_skills": ["RESTful API", "JavaScript"],
      "missing_skills": ["ReactJS", "React Hooks"],
      "explanation": "Điểm theo từng tiêu chí.",
      "field_scores": {
        "skills": { "score": 10, "status": "partial", "evidence": "RESTful API", "requirement": "ReactJS, RESTful API", "reason": "Chỉ khớp một phần.", "model": "model-version" }
      }
    },
    { "applicationId": "uuid", "status": "FAILED", "errorCode": "AI_UNAVAILABLE" }
  ]
}
```

Các giá trị điểm trong ví dụ chỉ minh họa cấu trúc. Mảng `results` sắp xếp theo `score` giảm dần; phần tử `FAILED` không có điểm và đặt cuối. Với nhiều đơn ứng tuyển, API cần phân trang cho mảng này.

## 3. Kết quả và lỗi

Trạng thái kết quả: `PENDING`, `SCORED`, `FAILED`. Task ranking có thêm `PARTIAL` khi chỉ một số đơn chấm thành công.

Kết quả `SCORED` giữ các trường chấm hữu ích của JSON AI (`score`, `semantic_score`, `skill_score`, `matched_skills`, `missing_skills`, `explanation`, `field_scores`) nhưng không trả `cv_summary`, `jd_summary`. Matching Service kiểm tra và chuẩn hóa dữ liệu trước khi trả; `applicationId`, trạng thái và phiên bản model do Matching Service bổ sung.

Nếu AI không trả kết quả: worker retry có giới hạn; hết lượt thì đánh dấu `FAILED` với `errorCode = AI_UNAVAILABLE` và không tạo điểm. Kết quả AI sai cấu trúc hoặc điểm ngoài giới hạn cũng không được lưu thành `SCORED`.

## 4. Dữ liệu và tích hợp

- Matching Service lấy dữ liệu qua gRPC nội bộ; không đọc trực tiếp database của Application Service hoặc Job Posting Service.
- Với ranking, worker gọi gRPC `GetApplicationMatchInput` để lấy `jobId`, định danh CV và URL tải bản sao CV được ký mới. Matching gọi tiếp gRPC `GetJobSnapshot` của Job Posting Service để lấy JD và `version` hiện tại; không dùng `jobSnapshot` cũ của đơn để chấm.
- Kết quả chỉ được dùng lại khi `jobVersion`, CV và `modelVersion` khớp với đầu vào hiện tại. Khi version job đổi, cần tạo kết quả chấm mới.
- Event `application.created` hiện chỉ mang ID. Contract này chưa quyết định có tự chấm khi nhận event hay chỉ chấm khi có yêu cầu API.
- Worker phải xử lý yêu cầu lặp an toàn và lưu kết quả trước khi xác nhận message.

**Cần chốt trước khi triển khai:** preview có lưu lâu dài hay có hạn sử dụng; ranking mới có thay thế ranking cũ hay giữ lịch sử.
