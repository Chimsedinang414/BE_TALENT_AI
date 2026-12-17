# Chat Service (`chat-service`)

### Gửi tin nhắn hàng loạt

`POST /api/v1/conversations/bulk-messages` yêu cầu JWT nhà tuyển dụng. Chạy V010 sau V009 trên MongoDB replica set hoặc sharded cluster. MongoDB standalone vẫn dùng được chat thường. Đặt `JOBS_SERVICE_URL` nếu job-posting-service không chạy tại `http://job-posting-service:3004`.

```json
{
  "clientRequestId": "8fa488d4-5401-4f16-9ce1-c6151853184c",
  "applicationIds": ["0aa6b84b-dddd-415f-b544-83dfc6f02915", "48737743-aeec-4ceb-a87e-02e8cc9cbb37"],
  "content": "Chào {{candidateName}}, bạn có quan tâm vị trí này không?",
  "attachedJobId": "36827b64-1bf9-4e56-9b5b-ab558aa38035"
}
```

- Mỗi đợt chọn 1–50 đơn. Giới hạn mặc định 3 đợt/phút/tài khoản qua `CHAT_BULK_PER_MINUTE`. Chat thường dùng hạn mức riêng. Tối đa 2.000 ký tự kể cả sau khi thay tên.
- Có thể bỏ `attachedJobId`. Nếu có, backend kiểm tra tin còn công khai, còn hạn và thuộc doanh nghiệp gửi. Tin đính kèm trong REST và realtime dùng `attachedJob.jobId` cùng `attachedJob.title`, độc lập với đơn gốc trong `context`.
- Mỗi người nhận có một giao dịch riêng. `SENT` xác nhận tin đã lưu, không xác nhận người nhận đã đọc. Đơn bị từ chối được liên hệ. Tin dùng ngữ cảnh đơn hợp lệ đầu tiên, các đơn hợp lệ khác cùng người được liên kết vào hội thoại.
- HTTP 200 có thể chứa `FAILED`. `totalCandidates` chỉ đếm ứng viên đã xác minh. Lỗi tra cứu theo đơn được tính vào `failedCount` với `candidateId` rỗng. Tổng thành công, thất bại và số bản trùng đã loại bằng số đơn đầu vào.
- Khi mất kết nối, gửi lại đúng nội dung, thứ tự đơn và mã đợt. Mã đang xử lý trả 409, được tiếp quản sau 5 phút nếu tiến trình gặp sự cố. Thay đổi payload với cùng mã trả 409. Biên nhận lưu 7 ngày trong `chat_bulk_requests`, không lưu token hay nội dung. Dùng mã mới khi muốn gửi một đợt khác.
- Kiểm thử tích hợp với `CHAT_TEST_MONGO_PORT` trỏ tới cổng localhost của replica set dùng một lần. Bộ test tự tạo database ngẫu nhiên, không dùng dữ liệu chat đang hoạt động.

### Lịch phỏng vấn trong hội thoại

Khi đã có hội thoại cho hồ sơ ứng tuyển, Chat Service nhận sự kiện từ `searchjob.application.events` và lưu tin `type=system`, `senderId=system`. Lời mời, cập nhật, phản hồi và hủy lịch đều dùng `MESSAGE_CREATED` cho cả hai bên. Chỉ người nhận thay đổi được tăng số chưa đọc. Tin này không mở khóa trạng thái chờ phản hồi và không phát thêm push ngoài thông báo phỏng vấn hiện có.

REST và WebSocket cùng trả trường tùy chọn `interview`. Dùng `content` làm văn bản dự phòng. Để hiển thị thẻ, nhóm theo `interviewId`, lấy `version` cao nhất và hiển thị giờ theo `timezone`. Khi phản hồi, dùng `invitationRevision` của lời mời hiện hành. Tin cũ là ảnh chụp lịch tại thời điểm phát sự kiện.

Bản nháp, hội thoại đã đóng, hết hạn, bị chặn hoặc sai người tham gia không nhận tin. Không tự tạo hội thoại hoặc đồng bộ ngược các sự kiện đã xử lý.

Microservice nhắn tin Realtime 1-1 nhẹ tài nguyên giữa **Nhà tuyển dụng** (chủ sở hữu doanh nghiệp) và **Ứng viên** trên nền tảng TalentAI, hỗ trợ đồng thời Web và Mobile.

## 1. Đặc điểm Kiến trúc & Tối ưu Hiệu năng

- **Java 21 + Virtual Threads (`spring.threads.virtual.enabled=true`)** & Spring Boot 3.5.16.
- **Giới hạn RAM thấp:** Container chỉ cần `384MB` (`-Xms96m -Xmx192m`), không kéo theo SDK thừa (Mail/Firebase được ủy quyền qua `notification-service`).
- **MongoDB Native TTL (`expireAt`):**
  - Hội thoại đang hoạt động / trúng tuyển (`hired`): tự xóa sau **90 ngày** không hoạt động.
  - Từ chối đơn không đóng chat. Khi tất cả đơn đã liên kết đều bị rút, hội thoại chuyển sang chỉ đọc. Đơn mới mở lại hội thoại. Mốc hết hạn của tin đã lưu được giữ nguyên.
- **Khóa hội thoại** là `companyId + candidateId`. Nhà tuyển dụng vẫn mở chat qua `applicationId` được xác minh. Tin thường có thể không gắn vị trí. Tin mở từ hồ sơ và sự kiện phỏng vấn có `context` riêng. Dùng `contexts` để tra cứu mọi đơn đã liên kết. Các trường đơn và vị trí ở cấp hội thoại là thông tin ban đầu.
- **Triển khai** trước khi bật phiên bản này, chạy `infrastructure/scripts/db-init/V009__company_candidate_chat.js` bằng mongosh sau V007. Khai báo `dryRun=true` để kiểm tra trước. Nếu có hội thoại trùng, hội thoại cũ đã đóng hoặc chặn chưa xác định công ty, script dừng trước khi ghi. Dữ liệu cũ được sao lưu trong `chat_v009_backup` tối đa 7 ngày, không vượt quá hạn của bản gốc.
- **Realtime STOMP WebSocket (`/ws/chat`):**
  - Định tuyến đích danh theo node (`chat:node:{instanceId}`), giao tiếp trực tiếp trong RAM nếu cùng node.
  - Trạng thái `typing` xử lý thuần RAM + Pub/Sub (0 ghi DB/Redis).
  - Đã xem (`read`) theo **Watermark Pattern** với mã tin nhắn UUIDv7.
- **Bảo mật Quyền Riêng tư (Zero-Admin-Access):** Không có API Admin đọc tin nhắn; tính năng Báo cáo (`POST /api/v1/conversations/{id}/report`) tự động chặn Nhà tuyển dụng và chỉ chuyển metadata phi nội dung sang `company-service`.

## 2. Cấu trúc Thư mục (Hexagonal Architecture)

```text
services/chat-service/
├── Dockerfile
├── pom.xml
└── src/
    ├── main/java/com/searchjob/chat/
    │   ├── adapter/
    │   │   ├── in/
    │   │   │   ├── kafka/      # ApplicationLifecycleKafkaConsumer
    │   │   │   ├── web/        # ConversationController, GlobalExceptionHandler, DTOs
    │   │   │   └── ws/         # ChatStompController (/app/chat.typing)
    │   │   └── out/
    │   │       ├── http/       # ApplicationVerificationHttpAdapter, CompanyReportHttpAdapter
    │   │       ├── messaging/  # TargetedRedisChatAdapter, KafkaOfflinePushAdapter, RateLimit
    │   │       └── persistence/# MongoDB Documents & Repositories
    │   ├── application/        # ChatApplicationService, MessageContentSanitizer
    │   ├── config/             # ChatServiceConfig, ChatWebSocketConfig
    │   ├── domain/             # Pure Domain Models, Exceptions & Inbound/Outbound Ports
    │   └── security/           # JwtAuthenticationFilter, StompChatAuthInterceptor, Registry
    └── test/java/com/searchjob/chat/
```

## 3. Cài đặt & Chạy Local

```bash
# Chạy hạ tầng (MongoDB, Redis, Kafka)
docker compose -f docker-compose.infra.yml up -d mongodb redis kafka

# Chạy unit tests
cd services/chat-service
mvn test

# Chạy ứng dụng local (cổng mặc định 3010)
mvn spring-boot:run
```

Swagger UI local: `http://localhost:3010/swagger-ui.html` (hoặc qua API Gateway tại `/docs`).

## 4. Quy tắc Đóng góp (Contributing)

- Giữ nguyên ranh giới Hexagonal: tầng `domain` không phụ thuộc Spring hay thư viện hạ tầng.
- Không ghi nội dung tin nhắn (`content`) ra log dưới mọi hình thức.
- Mọi thay đổi API phải cập nhật đồng bộ với `contracts/chat.openapi.yaml` và bổ sung Unit Test (`should_[expected]_when_[condition]`).
