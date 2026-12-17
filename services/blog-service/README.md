# Blog Service

Service quản lý bài blog bằng Markdown cho TalentAI. Xem [thiết kế](DESIGN.md) và [hợp đồng REST](../../contracts/blog.openapi.yaml).

## Chạy local với Docker Compose

Đặt `BLOG_DB_PASSWORD` trong `.env` ở thư mục gốc. Dùng cùng `JWT_SECRET` với auth-service và Gateway. Cấu hình `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` và `CLOUDINARY_API_SECRET` để admin tải ảnh bìa.

Chạy từ thư mục gốc. Lệnh áp dụng MongoDB migration dùng được cho cả database mới và volume đã tồn tại.

```sh
docker compose -f docker-compose.infra.yml up -d --wait mongodb redis
docker compose -f docker-compose.infra.yml exec -T mongodb sh -c 'mongosh --quiet --username "$MONGO_INITDB_ROOT_USERNAME" --password "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin --file /migrations/V008__blog_schema_and_indexes.js'
docker compose up -d --build blog-service api-gateway
```

Gateway phục vụ Swagger tại `/docs/`, mục **Blog Service**. Container blog sử dụng cổng nội bộ `3011` và health check `/health` (nhẹ, không truy vấn DB; `/actuator/health` vẫn khả dụng khi cần kiểm tra chi tiết). Với MongoDB Atlas, áp dụng migration `V008__blog_schema_and_indexes.js` bằng tài khoản quản trị DB, cấp quyền cho tài khoản runtime trên `searchjob_blog` và đặt `BLOG_MONGO_URI` trong môi trường triển khai.

## Luồng API

1. Admin gửi `POST /api/v1/admin/blog/posts` với `title` để tạo nháp. Có thể gửi `excerpt`, `contentMarkdown`, `categoryId` và `coverImageId`.
2. Admin có thể tải ảnh bìa trước bằng `POST /api/v1/admin/blog/media`, trường multipart `file`, sau đó dùng `id` trả về làm `coverImageId`. Giới hạn tệp mặc định là 5 MB, hỗ trợ JPEG, PNG và WebP. Ảnh trong Markdown dùng URL HTTPS.
3. `PATCH /api/v1/admin/blog/posts/{id}` lưu thay đổi. Gửi `version` hiện tại trong mỗi lần sửa, xuất bản hoặc ẩn. Nếu nhận `VERSION_CONFLICT`, tải lại bài trước khi gửi thay đổi mới.
4. `POST /api/v1/admin/blog/posts/{id}/publish` đăng bài ngay. Dùng `POST /api/v1/admin/blog/posts/{id}/hide` để gỡ bài khỏi trang công khai và giữ lịch sử.
5. Khách đọc danh sách qua `GET /api/v1/blog/posts?page=1&pageSize=20&category=ky-nang` và đọc chi tiết qua `GET /api/v1/blog/posts/{slug}`.

## Kiểm thử

```sh
mvn -f services/blog-service/pom.xml verify
```

Bộ kiểm thử chạy Spring MVC, xác thực JWT và truy vấn MongoDB qua Mongo server trong bộ nhớ. Có thể chạy trong CI mà không cần Docker hay thông tin Cloudinary.
