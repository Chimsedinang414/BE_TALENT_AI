# API Company Service

## Frontend và CORS

- `GET /api/v1/companies`, `/api/v1/companies/{id}`, `/api/v1/industries`,
  `/api/v1/locations`, `/health` và `/ready` cho phép truy cập không cần JWT.
- `/api/v1/recruiter/company` và các API con yêu cầu JWT có role RECRUITER.
- `/api/v1/admin/companies` và các API con yêu cầu JWT có role ADMIN.
- CORS mặc định cho phép `http://localhost:3000`, `http://localhost:5173`
  và hai origin tương ứng với `127.0.0.1`. Preflight OPTIONS hợp lệ không cần JWT.
- Đặt `COMPANY_CORS_ALLOWED_ORIGINS` trong environment hoặc `.env` để thay
  danh sách origin, phân tách bằng dấu phẩy, ví dụ
  `http://localhost:5173,https://app.example.com`. Không thêm dấu `/` cuối origin.
- FE gửi `Authorization: Bearer <accessToken>` cho API cần xác thực.
  Token sai/hết hạn vẫn trả 401, kể cả khi gửi kèm trên API public;
  thiếu role trả 403. Với API public, FE có thể bỏ header Authorization.
- Khi upload FormData, để trình duyệt tự đặt Content-Type kèm boundary.

Upload logo và ảnh bìa: xem [hướng dẫn upload ảnh](company-images.md).
Các trường `logoUrl` và `coverImageUrl` chỉ trả về trong response;
PUT thông tin công ty giữ nguyên ảnh hiện tại.

Base URL khi chạy trực tiếp: http://localhost:3003.

Upload logo/ảnh bìa nhận `multipart/form-data`, trường `file`, với JWT recruiter
và hồ sơ công ty đã được tạo. Hỗ trợ PNG, JPEG và WebP; tối đa 5 MB và
25 triệu pixel. Backend giải mã ảnh để kiểm tra nội dung trước khi gửi Cloudinary.

## Danh sách endpoint

| Method | Endpoint | Quyền | Mục đích |
| --- | --- | --- | --- |
| GET | /api/v1/recruiter/company | RECRUITER | Hồ sơ của user trong JWT |
| PUT | /api/v1/recruiter/company | RECRUITER | Tạo hoặc thay thế hồ sơ của chính mình |
| POST | /api/v1/recruiter/company/logo | RECRUITER | Upload logo lên Cloudinary |
| POST | /api/v1/recruiter/company/cover | RECRUITER | Upload ảnh bìa lên Cloudinary |
| GET | /api/v1/companies/{id} | Công khai | Thông tin công ty theo UUID |
| GET | /api/v1/industries | Công khai | Danh mục ngành nghề |
| GET | /api/v1/locations | Công khai | Danh mục địa điểm |
| POST | /api/v1/recruiter/company/verification | RECRUITER | Gửi yêu cầu xác minh |
| GET | /api/v1/admin/companies | ADMIN | Danh sách công ty, lọc trạng thái và phân trang |
| PATCH | /api/v1/admin/companies/{id}/verification | ADMIN | Duyệt hoặc từ chối xác minh |
| GET | /health | Công khai | Kiểm tra tiến trình |
| GET | /ready | Công khai | Kiểm tra kết nối database |

Các API bảo vệ yêu cầu header Authorization: Bearer <accessToken>. JWT cần subject là UUID user, expiration và mảng roles. Refresh token không được dùng làm access token. Không nhận userId hoặc quyền từ header tự đặt.

## Tạo/cập nhật hồ sơ

PUT /api/v1/recruiter/company

```json
{
  "name": "Talent AI",
  "description": "Giới thiệu doanh nghiệp.",
  "taxCode": "0123456789",
  "website": "https://example.com",
  "companySize": 50,
  "foundedYear": 2020,
  "contactEmail": "hr@example.com",
  "contactPhone": "0901234567",
  "address": "Địa chỉ văn phòng",
  "locationId": null,
  "industryId": null
}
```

- Bắt buộc: name, description, taxCode. Chuỗi được bỏ khoảng trắng ở hai đầu.
- name tối đa 255 ký tự; taxCode tối đa 50 và duy nhất trên toàn bộ hồ sơ.
- Các URL tối đa 2048 ký tự, dùng http hoặc https.
- companySize là số nhân viên thực tế, phải lớn hơn 0 nếu có.
- foundedYear từ 1 đến năm hiện tại theo UTC.
- contactEmail phải đúng định dạng, tối đa 255 ký tự; contactPhone tối đa 30; address tối đa 500.
- locationId và industryId là ID dương, phải tồn tại trong danh mục khi được truyền.
- Trường tùy chọn bị bỏ qua trong body hoặc có null được xóa khỏi hồ sơ khi PUT. Chuỗi tùy chọn rỗng được chuẩn hóa về null.
- userId lấy từ JWT; id, version, timestamp và verificationStatus được server quản lý.
- PUT đầu tiên tạo hồ sơ; các lần sau cập nhật cùng UUID. Cả hai trả HTTP 200.
- Đổi name hoặc taxCode đưa verificationStatus về UNVERIFIED để xác minh lại.
- Trường dữ liệu thông thường như mô tả, ảnh và email không làm mất trạng thái xác minh.
- Response là DTO; không trả entity JPA hoặc userId. Thông tin liên hệ và mã số thuế trong DTO cũng xuất hiện ở endpoint công khai.

Ví dụ response thành công, các trường hồ sơ khác được lược bỏ trong ví dụ:

```json
{
  "code": 200,
  "message": "Success",
  "data": {
    "id": "00000000-0000-0000-0000-000000000001",
    "name": "Talent AI",
    "verificationStatus": "UNVERIFIED",
    "location": null,
    "industry": null,
    "version": 0,
    "createdAt": "2026-10-28T00:00:00Z",
    "updatedAt": "2026-10-28T00:00:00Z"
  }
}
```

Khi có danh mục, location chứa id/name/region; industry chứa id/name/description. API công khai trả hồ sơ tồn tại ở mọi trạng thái, kèm verificationStatus để giao diện hiển thị nhãn phù hợp.

## Xác minh

1. Recruiter tạo hồ sơ, trạng thái UNVERIFIED.
2. POST /api/v1/recruiter/company/verification, không cần body: UNVERIFIED hoặc REJECTED chuyển sang PENDING.
3. Admin lấy danh sách: GET /api/v1/admin/companies?verificationStatus=PENDING&page=0&size=20.
4. Admin PATCH /api/v1/admin/companies/{id}/verification:

```json
{"status": "VERIFIED"}
```

Có thể thay VERIFIED bằng REJECTED. Chỉ công ty đang PENDING mới nhận quyết định. Quyết định trạng thái khác trả 400; chuyển trạng thái không hợp lệ trả 409.

Danh sách admin nhận page bắt đầu từ 0, size từ 1 đến 100; mặc định page=0, size=20. Sắp xếp createdAt và id giảm dần. data chứa content, page, size, totalElements, totalPages.

## Lỗi

```json
{
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "Invalid request data",
    "timestamp": "2026-10-28T00:00:00Z",
    "fieldErrors": [
      {"field": "name", "code": "NotBlank", "message": "must not be blank"}
    ]
  }
}
```

| HTTP | Code | Trường hợp |
| --- | --- | --- |
| 400 | VALIDATION_FAILED | Dữ liệu, UUID, JSON, tham số hoặc quyết định xác minh không hợp lệ |
| 401 | UNAUTHORIZED | Chưa đăng nhập |
| 401 | INVALID_TOKEN | Token sai chữ ký, hết hạn hoặc thiếu claim bắt buộc |
| 403 | FORBIDDEN | Không đúng vai trò |
| 404 | COMPANY_NOT_FOUND | Không tìm thấy hồ sơ |
| 404 | LOCATION_NOT_FOUND / INDUSTRY_NOT_FOUND | ID danh mục không tồn tại |
| 409 | TAX_CODE_ALREADY_EXISTS | Mã số thuế đang thuộc công ty khác |
| 409 | DATA_CONFLICT | Vi phạm unique/FK tại database, gồm cạnh tranh tạo hồ sơ |
| 409 | CONCURRENT_UPDATE | Hai giao dịch cập nhật cùng phiên bản |
| 409 | INVALID_VERIFICATION_TRANSITION | Gửi duyệt/ra quyết định không đúng trạng thái |
| 405 | METHOD_NOT_ALLOWED | HTTP method không hỗ trợ trên endpoint |
| 415 | UNSUPPORTED_MEDIA_TYPE | Body không có Content-Type phù hợp |
| 500 | INTERNAL_ERROR | Lỗi ngoài dự kiến |

Lỗi ngoài validation có fieldErrors rỗng. /ready trả 503 và status DOWN khi database không truy cập được. GET không tạo hoặc cập nhật dữ liệu.


## Ng?nh ngh? cha c?a v? tr? vi?c l?m (24/11/2026)

D?ng l?i GET/POST `/api/v1/admin/industries` v? GET/PUT/DELETE `/api/v1/admin/industries/{id}`;
ch? ADMIN ???c qu?n l?. GET `/api/v1/industries` cung c?p dropdown to?n b? ng?nh ngh?,
kh?ng ch? nh?ng ng?nh ngh? ?ang c? c?ng ty. V? tr? vi?c l?m ???c qu?n l? t?i job-posting-service,
tham chi?u t?y ch?n qua industryId.

DELETE v?n tr? 409 INDUSTRY_IN_USE n?u c? c?ng ty li?n k?t. Khi x?a th?nh c?ng, ghi s? ki?n
`company.industry_deleted` v?o company.outbox trong c?ng transaction. L?i ghi outbox l?m rollback thao t?c x?a.
Publisher hi?n c? g?i s? ki?n l?n `${COMPANY_KAFKA_TOPIC:searchjob.company.events}`:

```json
{
  "event_id": "<uuid>",
  "event_type": "company.industry_deleted",
  "event_version": "1.0",
  "timestamp": "<ISO-8601 UTC>",
  "source_service": "company-service",
  "payload": { "industry_id": 42 }
}
```

Job-posting x? l? b?t ??ng b?, gi? c?c v? tr? v? b? li?n k?t cha. Kh?ng c? transaction chung gi?a hai service;
Kafka l?i th? outbox gi? s? ki?n ?? g?i l?i. Tri?n khai consumer job-posting tr??c khi b?t thao t?c x?a cha.
