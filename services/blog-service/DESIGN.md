# Thiết kế `blog-service` cho TalentAI

`blog-service` quản lý bài blog của TalentAI. Admin soạn bài bằng Markdown, tải ảnh bìa lên Cloudinary, quản lý chuyên mục, rồi xuất bản hoặc ẩn bài. Khách đọc bài đã xuất bản qua API công khai.

## Kiến trúc

- Dùng Java 21, Spring Boot 3, Spring MVC, Spring Security, Spring Data MongoDB, Spring Boot Actuator và Springdoc. Tổ chức mã theo Controller, Service, Repository, Document và DTO.
- `controller` nhận HTTP và chuyển dữ liệu đầu vào cho `service`. `service` giữ nghiệp vụ bài viết, chuyên mục, Markdown và ảnh bìa. `repository` thực hiện truy vấn MongoDB trên các lớp trong `document`. `integration.cloudinary` gọi Cloudinary, còn `security` xử lý JWT và quyền truy cập.
- API Gateway chuyển tiếp `/api/v1/blog` và `/api/v1/admin/blog`. Frontend hiện tại gọi qua BFF và Gateway. Đề xuất cổng local `3011`, cấu hình qua `BLOG_SERVICE_PORT` và `BLOG_SERVICE_URL`.
- Blog xác minh chữ ký và thời hạn JWT do `auth-service` cấp. Tất cả API quản trị yêu cầu `ROLE_ADMIN`. Gateway tiếp tục áp dụng kiểm tra token bị thu hồi và kiểm tra quyền admin hiện có. Compose giữ cổng service trong mạng nội bộ, còn client truy cập qua Gateway. Các API đọc công khai phục vụ khách không đăng nhập.
- MongoDB dùng database `searchjob_blog` với tài khoản riêng `svc_blog`. Khai báo collection, validator và index bằng migration có phiên bản theo cơ chế hiện có. Cloudinary lưu ảnh trong thư mục riêng của blog. Bản đầu xử lý bài và chuyên mục trực tiếp qua MongoDB.
- Đặc tả REST sẽ nằm ở `contracts/blog.openapi.yaml` và được tham chiếu từ `contracts/openapi.yaml`. API dùng JSON camelCase, thời gian UTC theo ISO 8601 và định dạng lỗi `error.code`, `error.message`, `error.timestamp`.

## Nghiệp vụ xuất bản

| Thao tác | Điều kiện và kết quả |
| --- | --- |
| Tạo bài | ADMIN tạo bài ở trạng thái `DRAFT`. Tối thiểu cần tiêu đề. |
| Sửa bài | Mọi ADMIN có thể sửa. Thay đổi trên bài `PUBLISHED` có hiệu lực công khai ngay sau khi lưu thành công. |
| Xuất bản | `DRAFT` hoặc `HIDDEN` chuyển sang `PUBLISHED` khi có tiêu đề, slug hợp lệ và nội dung Markdown không rỗng. |
| Ẩn bài | `PUBLISHED` chuyển sang `HIDDEN`. API công khai loại bài khỏi danh sách và trả `404` khi truy cập theo slug. Admin vẫn mở và sửa được bài. |
| Đăng lại | ADMIN xuất bản lại từ `HIDDEN`. Giữ ngày xuất bản lần đầu để thứ tự công khai ổn định. |
| Phân loại | Một bài có thể không có chuyên mục hoặc có một chuyên mục. Mọi ADMIN có thể tạo và chỉnh sửa chuyên mục. |

- Ẩn là thao tác gỡ bài khỏi website. Hệ thống giữ nội dung, ảnh và lịch sử thao tác để admin có thể đăng lại.
- Lưu ID người tạo và người cập nhật từ JWT. Lịch sử bài ghi thao tác tạo, sửa, xuất bản và ẩn cùng người thực hiện, thời điểm và phiên bản. Thao tác đổi trạng thái ghi thêm trạng thái trước/sau.
- Dùng `version` để tránh hai admin ghi đè thay đổi của nhau. Mỗi thao tác sửa, xuất bản và ẩn gửi phiên bản mà admin đang xem. Cập nhật dữ liệu, phiên bản và lịch sử trong cùng một lần ghi document. Yêu cầu dùng phiên bản cũ trả `409`.
- Slug bài tự sinh từ tiêu đề khi tạo. Chuẩn hóa tiếng Việt, gồm dấu và chữ `đ`, sang ASCII thường với dấu gạch ngang. Slug tự sinh trùng thì thêm hậu tố số, còn slug do admin nhập bị trùng trả `409`. MongoDB thực thi tính duy nhất ngay cả khi có hai yêu cầu đồng thời.
- Admin được sửa slug trước lần xuất bản đầu. Từ lần xuất bản đầu, slug giữ cố định khi đổi tiêu đề, ẩn và đăng lại để giữ URL đã chia sẻ.
- Đề xuất chuyên mục tự sinh slug khi tạo và giữ slug khi đổi tên để các URL bộ lọc tiếp tục hoạt động.

## Dữ liệu MongoDB

| Collection | Trường chính | Chỉ mục |
| --- | --- | --- |
| `posts` | `id`, `title`, `slug`, `excerpt`, `contentMarkdown`, `contentHtml`, `coverImageId`, `categoryId`, `status`, `createdBy`, `updatedBy`, `createdAt`, `updatedAt`, `firstPublishedAt`, `version`, lịch sử thao tác | Slug duy nhất. Chỉ mục cho danh sách theo trạng thái, thời điểm xuất bản và ID, có thêm biến thể theo chuyên mục. |
| `categories` | `id`, `name`, `slug`, `createdBy`, `updatedBy`, `createdAt`, `updatedAt`, `version` | Slug duy nhất. |
| `media_assets` | `id`, `cloudinaryPublicId`, `secureUrl`, `format`, `width`, `height`, `uploadedBy`, `createdAt` | Cloudinary public ID duy nhất. |

## API dự kiến

| Method | Đường dẫn | Chức năng |
| --- | --- | --- |
| GET | `/api/v1/blog/posts` | Liệt kê bài đã xuất bản. Đề xuất `page`, `pageSize` và `category` theo slug chuyên mục. |
| GET | `/api/v1/blog/posts/{slug}` | Chi tiết bài đã xuất bản. |
| GET | `/api/v1/blog/categories` | Danh mục để frontend tạo bộ lọc. |
| GET, POST | `/api/v1/admin/blog/posts` | Liệt kê theo trạng thái hoặc tạo nháp. |
| GET, PATCH | `/api/v1/admin/blog/posts/{id}` | Xem nội dung biên tập hoặc cập nhật bài. |
| POST | `/api/v1/admin/blog/posts/{id}/publish` | Xuất bản hoặc đăng lại. |
| POST | `/api/v1/admin/blog/posts/{id}/hide` | Ẩn bài. |
| GET, POST | `/api/v1/admin/blog/categories` | Liệt kê hoặc tạo chuyên mục. |
| PATCH | `/api/v1/admin/blog/categories/{id}` | Cập nhật chuyên mục. |
| POST | `/api/v1/admin/blog/media` | Tải ảnh bìa lên bằng multipart và trả ID ảnh cùng URL HTTPS. |

Danh sách công khai trả tiêu đề, slug, tóm tắt, ảnh bìa, chuyên mục và ngày xuất bản. API chi tiết mới trả nội dung. Kết quả sắp theo `firstPublishedAt` giảm dần và dùng ID để phân định khi trùng thời điểm. DTO công khai bỏ các trường thao tác nội bộ. Đề xuất BFF và frontend đọc dữ liệu blog công khai không qua cache trong bản đầu để bài vừa sửa hoặc ẩn có hiệu lực ngay ở lần tải tiếp theo.

Khi sửa bài, bỏ qua trường không gửi. Gửi `categoryId: null` để bỏ chuyên mục. Server kiểm tra chuyên mục tồn tại nếu nhận ID.

| HTTP | Trường hợp |
| --- | --- |
| `400` | Sai dữ liệu, thiếu nội dung khi xuất bản hoặc tham chiếu chuyên mục không hợp lệ. |
| `401`, `403` | Thiếu JWT hợp lệ hoặc thiếu vai trò admin, tương ứng. |
| `404` | Không tìm thấy dữ liệu trong phạm vi người gọi được xem. |
| `409` | Trùng slug, phiên bản đã thay đổi hoặc trạng thái hiện tại không cho phép thao tác. |

## Markdown và ảnh

- Lưu Markdown gốc để admin tiếp tục soạn. Khi lưu, backend render sang HTML với HTML thô bị vô hiệu hóa, lọc thuộc tính và giao thức URL, rồi trả HTML đã xử lý cho frontend. Áp dụng cách hiển thị tương tự khi xem trước.
- Admin tải ảnh bìa lên qua backend. Backend kiểm tra kích thước và định dạng ảnh, giữ thông tin Cloudinary trong cấu hình service và chỉ nhận ảnh bìa có ID đã được blog ghi nhận. Đề xuất hỗ trợ JPEG, PNG, WebP với giới hạn cấu hình được.
- Ảnh trong nội dung được chèn bằng URL HTTPS có sẵn trong Markdown. Trình duyệt tải ảnh từ URL đó. URL ảnh bìa đã chia sẻ vẫn có thể truy cập theo chính sách phân phối Cloudinary sau khi ẩn bài.

## Điều kiện nghiệm thu

1. Khách đọc được bài `PUBLISHED`. Bài nháp hoặc đã ẩn vắng mặt ở cả danh sách lẫn API chi tiết.
2. Request chưa xác thực vào API quản trị nhận `401`. Tài khoản đã xác thực thiếu vai trò admin nhận `403`.
3. Admin tạo nháp, xuất bản, sửa bài công khai, ẩn và đăng lại. Hệ thống giữ lịch sử khi ẩn và bảo toàn phiên bản khi có hai yêu cầu cập nhật đồng thời.
4. Slug bài không trùng, phân trang ổn định, bộ lọc chuyên mục trả đúng bài, bài không có chuyên mục vẫn xuất hiện trong danh sách chung.
5. Nội dung hiển thị hỗ trợ ảnh qua URL HTTPS và loại HTML thô hoặc URL không hợp lệ. API tải ảnh bìa từ chối tệp sai định dạng hoặc quá giới hạn.
6. Kiểm thử xuyên Gateway xác nhận route công khai và quản trị. Migration chạy được trên môi trường mới và trên volume MongoDB đã có dữ liệu.

## Thứ tự triển khai

1. Viết hợp đồng REST cho frontend.
2. Tạo skeleton service, migration MongoDB, xác thực JWT và các route Gateway.
3. Triển khai bài viết, chuyên mục, Markdown, Cloudinary và kiểm thử tích hợp.
4. Đồng bộ Docker Compose, biến môi trường mẫu, Swagger Gateway và quy trình build của repo.
