# Upload ảnh công ty

Tạo hồ sơ bằng `PUT /api/v1/recruiter/company` trước khi upload ảnh.

| Method | Endpoint | Quyền |
| --- | --- | --- |
| POST | /api/v1/recruiter/company/logo | RECRUITER |
| POST | /api/v1/recruiter/company/cover | RECRUITER |

Gửi `Authorization: Bearer <accessToken>` và multipart form-data với trường
`file` kiểu File. Chấp nhận PNG/JPEG, tối đa 5 MiB và 25 triệu pixel.
Không tự đặt Content-Type khi gửi FormData từ trình duyệt.

Response HTTP 200 là `ApiResponse<CompanyResponse>`, chứa `logoUrl` và
`coverImageUrl`. `public_id` chỉ lưu nội bộ. PUT thông tin công ty không nhận
URL ảnh và không xóa ảnh đã upload. Ảnh cũ được xóa sau khi database commit;
nếu lưu thất bại thì ảnh mới được dọn. Lỗi dọn ảnh được ghi log để xử lý lại,
chưa có hàng đợi retry tự động.

## Cấu hình

Đặt `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` và
`CLOUDINARY_FOLDER_PREFIX` (mặc định `searchjob`) trong environment hoặc `.env`.
File `.env` được đọc từ working directory của Java; khi chạy bằng IDE, đặt
working directory là `services/company-service`. Không commit secret.
Cloudinary là dịch vụ bên ngoài, không cần thêm container vào compose infra.

Database local dùng Hibernate `ddl-auto: update`. Với database quản lý bằng
SQL, áp dụng `docs/sql/03_company_images.sql` trước khi triển khai code mới.

## Gọi thử bằng PowerShell

```powershell
$token = "YOUR_RECRUITER_JWT"
curl.exe -X POST "http://localhost:3003/api/v1/recruiter/company/logo" `
  -H "Authorization: Bearer $token" `
  -F "file=@D:/images/logo.png"
```

Các lỗi: 400 thiếu/rỗng file hoặc kích thước pixel không hợp lệ; 401 chưa xác
thực; 403 sai role; 404 chưa có công ty; 409 cập nhật xung đột; 413 quá dung
lượng; 415 nội dung không phải PNG/JPEG; 502 Cloudinary upload thất bại.
