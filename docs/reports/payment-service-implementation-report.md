# BÁO CÁO TRIỂN KHAI: PAYMENT-SERVICE (GIAI ĐOẠN 1)

> **Dự án:** Hệ thống tìm kiếm việc làm & tuyển dụng thông minh (TalentAI / Search Job Platform)  
> **Dịch vụ:** `payment-service` (Spring Boot 3.5.16, Java 21, PostgreSQL, Kafka, PayOS)  
> **Ngày hoàn thành:** 01/11/2026  
---

## 1. Tổng Quan Nhiệm Vụ (Executive Summary)

Theo kế hoạch triển khai Thanh toán & Gói dịch vụ, **Giai đoạn 1** tập trung xây dựng hoàn chỉnh microservice **`payment-service`** độc lập, phục vụ nhà tuyển dụng thanh toán mua gói và mua lẻ qua cổng thanh toán **PayOS** (chuẩn VietQR Napas247 liên ngân hàng):

1. **Khởi tạo dự án & kiến trúc:**
   - Xây dựng service Spring Boot 3.5.16 trên Java 21, cấu hình Database-per-Service (schema `payment` trên database `searchjob_payments`).
   - Cấu hình Flyway migration cho 5 bảng dữ liệu cốt lõi: `orders`, `transactions`, `webhook_logs`, `idempotency_keys`, `outbox`.
2. **Tích hợp cổng thanh toán PayOS (Adapter Pattern):**
   - Thiết kế abstraction `PaymentGatewayPort` và adapter `PayOSAdapter`.
   - Cơ chế ký số và xác thực chữ ký số HMAC-SHA256 (`PayOSSignatureUtils`) theo chuẩn PayOS.
   - Hỗ trợ Mock mode tự động khi chưa có API keys thực tế, giúp local dev và test suôn sẻ.
3. **Bảo mật & Quản lý đơn hàng (Orders & Webhook):**
   - API `POST /api/v1/orders`: Tạo đơn hàng và sinh link thanh toán/mã QR VietQR (yêu cầu role `RECRUITER` hoặc `ADMIN`).
   - API `GET /api/v1/orders/{id}`: Tra cứu trạng thái đơn hàng (kiểm tra ownership từ JWT).
   - API `GET /api/v1/orders/my`: Danh sách đơn hàng của nhà tuyển dụng.
   - API `POST /api/v1/webhooks/payos`: Nhận webhook callback từ PayOS, ghi audit log, xác thực chữ ký HMAC-SHA256, xử lý Idempotent chống duplicate payment.
4. **Độ tin cậy & Event-Driven (Transactional Outbox Pattern):**
   - Ghi event `payment.completed` vào bảng `payment.outbox` trong cùng transaction DB khi cập nhật trạng thái đơn sang `PAID`.
   - Scheduled Poller `OutboxPollerService` đẩy event lên Kafka topic `searchjob.payment.events`.
   - Scheduled Sweeper `PendingOrderSweeperService` tự động đồng bộ đối soát đơn `PENDING` quá hạn với PayOS.
5. **Kiểm thử tự động:**
   - Bộ 24 test cases hoàn chỉnh kiểm thử từ chữ ký HMAC, Service layer, Outbox poller đến Controller MockMvc và JWT Security.

---

## 2. Kiến Trúc Giải Pháp & Sơ Đồ Luồng (Architecture & Workflow)

```mermaid
sequenceDiagram
    autonumber
    actor Recruiter as Nhà tuyển dụng (FE)
    participant Gateway as API Gateway
    participant PaySvc as payment-service (OrderController)
    participant PayOS as Cổng thanh toán PayOS
    participant WebhookCtrl as payment-service (WebhookController)
    participant OutboxPoller as OutboxPollerService
    participant Kafka as Kafka (searchjob.payment.events)

    Recruiter->>Gateway: POST /api/v1/orders (itemType, amount, returnUrl)
    Gateway->>PaySvc: Chuyển tiếp request kèm Bearer JWT (userId, ROLE_RECRUITER)
    PaySvc->>PayOS: Gọi REST API tạo payment link (orderCode, amount, signature)
    PayOS-->>PaySvc: Trả về checkoutUrl và qrCode
    PaySvc->>PaySvc: Lưu Order (status = PENDING) vào DB
    PaySvc-->>Recruiter: 201 Created (orderId, orderCode, paymentUrl, qrCode)

    Recruiter->>PayOS: Quét mã VietQR trên ứng dụng Ngân hàng
    PayOS->>WebhookCtrl: POST /api/v1/webhooks/payos (payload + signature)
    WebhookCtrl->>WebhookCtrl: 1. Ghi nhận webhook_logs
    WebhookCtrl->>WebhookCtrl: 2. Kiểm tra chữ ký HMAC SHA256
    WebhookCtrl->>WebhookCtrl: 3. Khóa dòng Order (Pessimistic Lock) & Check Idempotency
    WebhookCtrl->>WebhookCtrl: 4. [ACID Transaction] Update Order=PAID + Tạo Transaction + Lưu OutboxEvent
    WebhookCtrl-->>PayOS: 200 OK {"status": "success"}

    OutboxPoller->>OutboxPoller: Quét bảng payment.outbox (published_at IS NULL)
    OutboxPoller->>Kafka: Publish topic 'searchjob.payment.events'
    OutboxPoller->>OutboxPoller: Đánh dấu published_at = NOW()
```

---

## 3. Chi Tiết Các File & Hàm Đã Triển Khai (Implemented Files & Methods)

### 3.1. Cấu hình & Hạ tầng
| File | Vị trí | Mô tả |
| :--- | :--- | :--- |
| `pom.xml` | [services/payment-service/pom.xml](file:///d:/Project/Search%20Job/services/payment-service/pom.xml) | Cấu hình Spring Boot 3.5.16, Java 21, JPA, PostgreSQL, Flyway, Kafka, JJWT, SpringDoc OpenAPI 2.8.6, Surefire |
| `Dockerfile` | [services/payment-service/Dockerfile](file:///d:/Project/Search%20Job/services/payment-service/Dockerfile) | Multi-stage build (Maven 3.9 + Eclipse Temurin 21 Alpine), non-root user `appuser`, healthcheck endpoint |
| `application.yml` | [services/payment-service/src/main/resources/application.yml](file:///d:/Project/Search%20Job/services/payment-service/src/main/resources/application.yml) | Cấu hình cổng 3008, PostgreSQL datasource `searchjob_payments`, schema `payment`, Flyway, Kafka, PayOS properties, cấu hình SpringDoc Swagger UI |
| `OpenApiConfig.java` | [config/OpenApiConfig.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/config/OpenApiConfig.java) | Khởi tạo OpenAPI 3.0 spec, thông tin metadata dịch vụ, máy chủ Local/Gateway, và cấu hình Bearer JWT SecurityScheme |
| `V1__initial_payment_schema.sql` | [services/payment-service/src/main/resources/db/migration/V1__initial_payment_schema.sql](file:///d:/Project/Search%20Job/services/payment-service/src/main/resources/db/migration/V1__initial_payment_schema.sql) | DDL tạo 5 bảng: `orders`, `transactions`, `webhook_logs`, `idempotency_keys`, `outbox` |

### 3.2. Thực thể Dữ liệu (Entities) & Repositories
| Class | File | Các trường / Hàm trọng tâm |
| :--- | :--- | :--- |
| `Order` | [entity/Order.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/entity/Order.java) | `id`, `orderCode`, `userId`, `itemType`, `amount`, `status`, `paymentUrl`, `qrCodeUrl`, `expiresAt` |
| `Transaction` | [entity/Transaction.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/entity/Transaction.java) | `id`, `order`, `provider`, `providerTxnId`, `amount`, `status`, `rawResponse` |
| `WebhookLog` | [entity/WebhookLog.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/entity/WebhookLog.java) | Audit log: `provider`, `headers`, `payload`, `signatureValid`, `ipAddress` |
| `OutboxEvent` | [entity/OutboxEvent.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/entity/OutboxEvent.java) | Transactional Outbox: `aggregateType`, `aggregateId`, `eventType`, `payload`, `publishedAt`, `retryCount` |
| `OrderRepository` | [repository/OrderRepository.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/repository/OrderRepository.java) | `findByOrderCodeWithLock(Long orderCode)` (Pessimistic Lock), `findExpiredOrders(...)` |
| `TransactionRepository` | [repository/TransactionRepository.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/repository/TransactionRepository.java) | `findByProviderAndProviderTxnId(String provider, String providerTxnId)` |
| `OutboxRepository` | [repository/OutboxRepository.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/repository/OutboxRepository.java) | `findUnpublishedEvents()` (quét 50 events chưa publish) |

### 3.3. Tích hợp Cổng PayOS (Gateway Adapter)
| Class | File | Hàm quan trọng |
| :--- | :--- | :--- |
| `PaymentGatewayPort` | [gateway/PaymentGatewayPort.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/gateway/PaymentGatewayPort.java) | Interface hợp đồng cổng thanh toán: `createPaymentLink`, `verifyWebhookSignature`, `getPaymentLinkInfo`, `cancelPaymentLink` |
| `PayOSSignatureUtils` | [gateway/payos/PayOSSignatureUtils.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/gateway/payos/PayOSSignatureUtils.java) | `calculateHmacSha256(...)`, `createPaymentRequestDataString(...)`, `createWebhookDataString(...)`, `verifyWebhookSignature(...)` |
| `PayOSAdapter` | [gateway/payos/PayOSAdapter.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/gateway/payos/PayOSAdapter.java) | `createPaymentLink(...)` (gọi PayOS REST API `/v2/payment-requests`), `verifyWebhookSignature(...)`, `getPaymentLinkInfo(...)`, `isMockMode()` |

### 3.4. Nghiệp vụ (Service Layer)
| Service | File | Hàm quan trọng |
| :--- | :--- | :--- |
| `OrderService` | [service/OrderService.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/service/OrderService.java) | `createOrder(...)`, `getOrderById(...)`, `getMyOrders(...)`, `generateUniqueOrderCode(...)` |
| `PaymentWebhookService` | [service/PaymentWebhookService.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/service/PaymentWebhookService.java) | `processPayOSWebhook(...)` (Ghi log -> Verify chữ ký -> Idempotency check -> Update Order & Transaction -> Lưu OutboxEvent) |
| `OutboxPollerService` | [service/OutboxPollerService.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/service/OutboxPollerService.java) | `processOutbox()` (Scheduled chạy mỗi 1s quét outbox đẩy lên Kafka topic `searchjob.payment.events`), `markAsPublished(...)`, `incrementRetry(...)` |
| `PendingOrderSweeperService` | [service/PendingOrderSweeperService.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/service/PendingOrderSweeperService.java) | `sweepExpiredPendingOrders()` (Scheduled 5 phút đối soát và đóng đơn quá hạn) |

### 3.5. Controllers & Security
| Component | File | Điểm nổi bật |
| :--- | :--- | :--- |
| `OrderController` | [controller/OrderController.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/controller/OrderController.java) | `POST /api/v1/orders` (201 Created), `GET /api/v1/orders/{id}`, `GET /api/v1/orders/my` |
| `WebhookController` | [controller/WebhookController.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/controller/WebhookController.java) | `POST /api/v1/webhooks/payos` (nhận callback, bóc tách IP và Headers) |
| `HealthController` | [controller/HealthController.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/controller/HealthController.java) | `GET /health`, `GET /ready` (200 OK) |
| `GlobalExceptionHandler` | [exception/GlobalExceptionHandler.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/exception/GlobalExceptionHandler.java) | Format lỗi chuẩn TalentAI: `VALIDATION_FAILED`, `ORDER_NOT_FOUND`, `INVALID_WEBHOOK_SIGNATURE`, `FORBIDDEN` |
| `JwtAuthenticator` | [security/JwtAuthenticator.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/security/JwtAuthenticator.java) | Xác thực token JWT, ánh xạ quyền `ROLE_RECRUITER`, `ROLE_ADMIN` |
| `SecurityConfig` | [config/SecurityConfig.java](file:///d:/Project/Search%20Job/services/payment-service/src/main/java/com/searchjob/payment/config/SecurityConfig.java) | Stateless JWT Security, mở công khai `/health`, `/swagger-ui/**`, `/api/v1/webhooks/**`, bảo vệ `/api/v1/orders/**` |

---

## 4. Kết Quả Kiểm Thử (Test Suite Execution)

Toàn bộ 24 test cases đã được thực thi và vượt qua 100% với thời gian chạy tối ưu:

| Nhóm Kiểm Thử | Test Class | Số Test | Trạng Thái | Mô Tả Phạm Vi |
| :--- | :--- | :---: | :---: | :--- |
| **Cryptography** | `PayOSSignatureUtilsTest` | 6 | **PASS** | Kiểm tra HMAC-SHA256, chuẩn hóa chuỗi dữ liệu bảng chữ cái, xác thực chữ ký |
| **Service Layer** | `OrderServiceTest` | 4 | **PASS** | Tạo đơn hàng, phân quyền chủ sở hữu, lỗi không tìm thấy đơn |
| **Webhook & Idempotency** | `PaymentWebhookServiceTest` | 4 | **PASS** | Xử lý webhook thành công, từ chối chữ ký giả mạo, chặn callback trùng lặp |
| **Transactional Outbox** | `OutboxPollerServiceTest` | 2 | **PASS** | Quét outbox chưa publish đẩy lên Kafka, tự động tăng retry count khi lỗi |
| **Controller WebMvc** | `OrderControllerTest` | 3 | **PASS** | Test `POST /orders` (201 Created), validation input (400), `GET /orders/{id}` |
| **Webhook Controller** | `WebhookControllerTest` | 2 | **PASS** | Test `POST /webhooks/payos` (200 OK), xử lý chữ ký không hợp lệ (400) |
| **JWT Security** | `JwtAuthenticatorTest` | 3 | **PASS** | Xác thực JWT hợp lệ, từ chối token hết hạn, trích xuất roles |
| **TỔNG CỘNG** | **7 Test Classes** | **24** | **100% PASS** | **0 Failures, 0 Errors, 0 Skipped** |

---

## 5. Kế Hoạch Bước Tiếp Theo (Next Phase Roadmap)

- **Giai đoạn 2 (`subscription-service`):**
  - Khởi tạo service `subscription-service` (cổng 3009, schema `subscription`).
  - Quản lý danh mục gói (`plans`), tính năng linh hoạt (`plan_features`), hồ sơ thuê bao (`subscriptions`).
  - Lắng nghe Kafka event `payment.completed` từ `searchjob.payment.events` để tự động kích hoạt/gia hạn gói và reset hạn mức.
  - Cung cấp API nội bộ `/api/v1/internal/subscriptions/usage/consume` để `job-posting-service` kiểm tra hạn mức đăng tin.
- **Giai đoạn 3:** Hoàn thiện luồng mua lẻ đẩy tin tuyển dụng (`JOB_BOOST`) và notification email.

