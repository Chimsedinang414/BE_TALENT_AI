# Matching Service — contract hiện tại

Service chấm ứng viên theo event `application.created` và có API cho nhà tuyển dụng
xem kết quả. Preview cho ứng viên vẫn hoạt động độc lập.

## Ứng viên tạo preview

`POST /api/v1/matching/previews` với bearer token của ứng viên và body:

```json
{ "cvId": "uuid", "jobId": "uuid" }
```

Chỉ chủ sở hữu CV được gọi. Service tải CV hiện tại, lấy JD và version job hiện
tại, gửi sang AI server rồi lưu kết quả. Kết quả `SCORED` được dùng lại khi ứng
viên, CV/version và nội dung CV, version job, version model không đổi.

Response `200` gồm `matchId`, `cvId`, `resumeVersionId`, `jobId`, `jobVersion`,
`status` và chi tiết điểm khi chấm thành công. Nếu AI không khả dụng, kết quả có
`status: FAILED` và `errorCode: AI_UNAVAILABLE` được lưu; request trả `503` kèm `matchId`.

## Ứng viên đọc preview

`GET /api/v1/matching/previews/{matchId}` với bearer token của ứng viên.
Chỉ chủ sở hữu CV được xem kết quả đã lưu.

## Nhà tuyển dụng xem kết quả

Tất cả API dưới đây yêu cầu bearer token của nhà tuyển dụng có quyền đọc application.
Matching Service xác minh quyền qua Application Service trước khi đọc kết quả.

- `GET /api/v1/matching/applications/{applicationId}` trả điểm và `details` của
  một đơn. Khi chưa có kết quả chấm, trả `status: NOT_SCORED`, `score: null`.
- `POST /api/v1/matching/applications/results:batch` nhận
  `{ "jobId": "uuid", "applicationIds": ["uuid"] }` (tối đa 100 ID), trả kết quả
  theo đúng thứ tự đầu vào để ghép với danh sách application trên FE.
- `GET /api/v1/matching/jobs/{jobId}/rankings?page=0&size=20` trả kết quả
  `SCORED` theo điểm giảm dần, với `applicationId`, `score`, `rank`, `scoredAt`.
  Mỗi application chỉ xuất hiện một lần; nếu có nhiều phiên bản chấm, lấy bản mới nhất.

`NOT_SCORED` chỉ có nghĩa là chưa tìm thấy kết quả thành công. Trạng thái này
không phân biệt event đang chờ, đang retry hay đã vào DLQ.
