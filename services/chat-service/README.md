# Chat Service (`chat-service`)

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
  - Đơn bị từ chối (`rejected`) hoặc ứng viên rút đơn (`withdrawn`): tự khóa chỉ-đọc (`CLOSED`) ngay lập tức qua Kafka `searchjob.application.events` và tự xóa sau **7 ngày**.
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
