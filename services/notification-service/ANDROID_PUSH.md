# Thông báo đẩy Android qua FCM

## Cấu hình

- Mặc định `FIREBASE_ENABLED=false`. Khi tắt, hệ thống vẫn nhận đăng ký thiết bị nhưng không tạo hoặc gửi tác vụ push.
- Đặt `FIREBASE_ENABLED=true` và `FIREBASE_SERVICE_ACCOUNT_BASE64` trong kho bí mật của môi trường chạy. Giá trị thứ hai là Base64 một dòng của JSON tài khoản dịch vụ cùng dự án Firebase với app Android. Không commit khóa hay chuỗi Base64.
- Tạo lại container bằng `docker compose up -d --no-deps --force-recreate notification-service` sau khi cập nhật biến môi trường và image.
- MongoDB cần quyền tạo index trên `notification_devices`. Lần đăng ký đầu tiên tạo hai unique index cho `token` và `installationId` (sparse). Bản ghi cũ thiếu installationId vẫn dùng được.

## API cho mobile

Cả hai endpoint cần `Authorization: Bearer <access_token>`. Backend lấy chủ thiết bị từ JWT.

### Đăng nhập và làm mới token

Gọi `POST /api/v1/notifications/devices` với Content-Type `application/json` khi đăng nhập và mỗi khi Firebase cấp token mới.

```json
{
  "platform": "ANDROID",
  "token": "<native FCM token>",
  "installationId": "c2be6492-0f00-44c6-a8b9-38f232f31c04"
}
```

Tạo UUID ngẫu nhiên một lần cho từng bản cài đặt và lưu trên máy. Thay UUID ví dụ bằng UUID của app. Expo lấy token gốc từ `getDevicePushTokenAsync().data`. Client cũ có thể bỏ installationId nhưng khi đó chỉ chống trùng theo token. Để nâng cấp, gửi UUID cùng token đang dùng trước khi đổi token.

```json
{"success":true,"data":{"id":"<registration-id>","platform":"android"}}
```

Lưu `data.id` dưới dạng chuỗi. Đây là mã đăng ký dùng để hủy, có thể khác installationId. API trả 400 khi dữ liệu sai, 409 khi token hoặc bản cài đặt thuộc đăng ký khác.

### Đăng xuất và đổi tài khoản

Gọi `DELETE /api/v1/notifications/devices/{id}` với mã đăng ký đã lưu và JWT của tài khoản cũ trước khi xóa phiên. Kết quả thành công là `{"success":true,"data":{"removed":true}}`. Mã 404 cho biết đăng ký không tồn tại trong tài khoản hiện tại. Nếu mất mạng khi đăng xuất, app cần thu hồi token FCM cục bộ và xử lý hủy đăng ký khi có thể. Backend không tự chuyển thiết bị còn liên kết sang tài khoản khác.

## Dữ liệu thông báo

FCM gửi tiêu đề, bản xem trước nội dung cùng `data.notificationId`, `data.type`, `data.actionUrl`. Khi có dữ liệu tương ứng, backend thêm `applicationId`, `jobId`, `interviewId`, `conversationId`. Các giá trị là chuỗi. Mobile kiểm tra phiên và quyền truy cập trước khi mở chi tiết, dùng notificationId để tránh hiển thị trùng.

Push tuân theo tùy chọn từng loại thông báo. Email thuần và OTP không được chuyển sang FCM. Trạng thái SENT nghĩa là FCM đã nhận yêu cầu gửi cho ít nhất một thiết bị và không có lỗi vĩnh viễn. Không bảo đảm điện thoại đã hiển thị. SKIPPED nghĩa là không còn thiết bị nhận hợp lệ hoặc push bị tắt trước khi gửi.

## Kiểm thử

Chạy `mvn test` tại thư mục service. Để chạy thêm kiểm thử tích hợp, đặt `PUSH_TEST_MONGO_PORT` thành cổng MongoDB tạm trên 127.0.0.1. Các test tạo database riêng có tiền tố `push_test_` và dùng Firebase giả lập. Dùng container tạm, không dùng MongoDB đang phục vụ ứng dụng.
