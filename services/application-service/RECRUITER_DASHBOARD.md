# API thống kê tuyển dụng

Hai API thuộc **application-service** (local port `3005`), được gateway chuyển tiếp qua
prefix `/api/v1/recruiter`. Gửi `Authorization: Bearer <access-token>`, cần role
`RECRUITER` và permission `application:read` hoặc `application:*`.

Công ty được xác định qua Company Service bằng token của người gọi. Thống kê bao gồm
hồ sơ của mọi tin thuộc công ty đó, không chỉ tin do tài khoản hiện tại tạo, và vẫn
bao gồm hồ sơ của tin đã đóng/xóa. Client không chọn phạm vi bằng `companyId`.

## 1. Bốn thẻ thống kê

`GET /api/v1/recruiter/dashboard/summary`

```json
{
  "success": true,
  "data": {
    "totalApplications": 100,
    "reviewing": 20,
    "hired": 10,
    "rejected": 15
  }
}
```

| Field | Ý nghĩa |
| --- | --- |
| `totalApplications` | Tổng số đơn ứng tuyển, gồm mọi trạng thái, kể cả `withdrawn` |
| `reviewing` | Số đơn có trạng thái hiện tại đúng bằng `reviewing` |
| `hired` | Số đơn có trạng thái hiện tại là `hired` |
| `rejected` | Số đơn có trạng thái hiện tại là `rejected` |

Không đếm số ứng viên duy nhất: một người ứng tuyển hai tin là hai đơn. Ba trạng thái
trên không bao phủ toàn bộ vòng đời nên tổng ba nhóm có thể nhỏ hơn `totalApplications`.
API này luôn thống kê toàn bộ thời gian; bộ lọc biểu đồ không làm thay đổi bốn thẻ.
Công ty chưa có hồ sơ nhận bốn giá trị `0`.

## 2. Biểu đồ số lượng ứng tuyển

`GET /api/v1/recruiter/dashboard/application-trends?period=6m`

| `period` | Khoảng thời gian | Chia mốc |
| --- | --- | --- |
| `1m` | Tháng hiện tại đến thời điểm gọi | Ngày |
| `2m` | Tháng hiện tại và 1 tháng trước | Tháng |
| `3m` | Tháng hiện tại và 2 tháng trước | Tháng |
| `6m` | Tháng hiện tại và 5 tháng trước, mặc định | Tháng |
| `1y` | Tháng hiện tại và 11 tháng trước | Tháng |
| `all` | Từ tháng đầu tiên công ty có hồ sơ đến hiện tại | Tháng |

Các khoảng tính theo **tháng dương lịch, bao gồm tháng hiện tại**, theo múi giờ
`Asia/Ho_Chi_Minh`, không phải số ngày cố định hay số tháng đã hoàn tất. Ví dụ gọi
`period=3m` lúc 12:00 ngày 07/12/2026 giờ Việt Nam:

```json
{
  "success": true,
  "data": {
    "period": "3m",
    "interval": "month",
    "timezone": "Asia/Ho_Chi_Minh",
    "from": "2026-09-30T17:00:00Z",
    "to": "2026-12-07T05:00:00Z",
    "totalApplications": 30,
    "buckets": [
      {"date": "2026-10-01", "count": 12},
      {"date": "2026-11-01", "count": 18},
      {"date": "2026-12-01", "count": 0}
    ]
  }
}
```

- Lọc theo **thời điểm nộp** `createdAt`, cận đầu `from` bao gồm, cận cuối `to` loại trừ.
  Đổi trạng thái sau đó không làm mất lượt ứng tuyển của tháng đã nộp.
- `totalApplications` là tổng lượt trong khoảng đã chọn, bằng tổng `count` các mốc.
- `date` là ngày theo giờ Việt Nam; mốc tháng dùng ngày đầu tháng. Mốc được trả tăng dần.
- Bổ sung mốc không có dữ liệu bằng `0`, đến ngày hiện tại (`1m`) hoặc tháng hiện tại.
  Không sinh các ngày/tháng tương lai.
- `all` với công ty chưa có hồ sơ trả một mốc tháng hiện tại bằng `0`.
- `period` phân biệt hoa/thường; giá trị ngoài danh sách trả `400 VALIDATION_FAILED`.
- Không cần truyền `from`, `to`, `groupBy` hoặc timezone; backend xác định theo `period`.

## Lỗi và tính nhất quán

- `401`: thiếu hoặc sai token; `403`: thiếu role/permission.
- `404 COMPANY_NOT_FOUND`: recruiter chưa có công ty, theo Company Service.
- `503 DEPENDENCY_UNAVAILABLE`: Company Service hoặc Elasticsearch không sẵn sàng;
  lỗi không được chuyển thành thống kê `0`.
- Dữ liệu đọc từ Elasticsearch theo CQRS hiện có, có độ trễ Debezium/Kafka/CDC sau khi
  nộp hoặc đổi trạng thái. Không đọc trực tiếp PostgreSQL để bỏ qua độ trễ.
- Bản ghi đánh dấu `deleted=true` bị loại khỏi cả hai API. GET không ghi database/index.
- Dùng aggregation và tổng đếm chính xác, không lấy từng trang hồ sơ để cộng trên frontend;
  số đếm không bị giới hạn ở 10.000 kết quả tìm kiếm.

Chưa triển khai API lịch phỏng vấn trong đợt này.
