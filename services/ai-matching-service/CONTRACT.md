# Matching Service — contract hiện tại

Service hiện chỉ mở API cho ứng viên xem trước mức độ phù hợp. Domain `APPLICATION`,
gRPC lấy dữ liệu đơn ứng tuyển và các bảng kết quả/xếp hạng vẫn được giữ làm bộ
khung cho luồng nhà tuyển dụng sau này. Hiện không có endpoint hoặc worker chấm
toàn bộ application của một job.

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
`status: FAILED` và `errorCode: AI_UNAVAILABLE`.

## Ứng viên đọc preview

`GET /api/v1/matching/previews/{matchId}` với bearer token của ứng viên.
Chỉ chủ sở hữu CV được xem kết quả đã lưu.
