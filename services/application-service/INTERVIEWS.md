# API phỏng vấn TalentAI

## Phạm vi đã triển khai

Module nằm trong `application-service`, theo các lớp domain → usecase → interfaceadapter → infrastructure đang có. Mỗi lịch thuộc đúng một `applicationId`; một hồ sơ có nhiều buổi/vòng. Backend lấy ứng viên, công ty và tin từ hồ sơ, không tin các ID này do client tự khai.

Đã có tạo nháp/gửi ngay, gửi lại lời mời đang chờ, ứng viên xác nhận/từ chối, đổi lịch, hủy, danh sách theo công ty/ứng viên/hồ sơ, audit và ghi/sửa kết quả nội bộ. Khi gửi hoặc đổi lịch đã gửi, notification-service tạo thông báo trong ứng dụng và enqueue email có ngày giờ, múi giờ, vòng, hình thức, link/địa chỉ và lời nhắn. Email lời mời/cập nhật dùng bố cục tối với điểm nhấn tím, không hiển thị người phỏng vấn; trường interviewers vẫn được giữ trong API lịch. Nút xác nhận mở hồ sơ trên TalentAI, không ghi phản hồi trực tiếp từ email.

Code và migration đã được kiểm tra trên môi trường QA. Việc build lại các container đang chạy, áp dụng migration lên database thật và kết nối frontend thật là bước triển khai riêng; các thao tác kiểm thử không gửi email tới ứng viên thật.

### Trạng thái triển khai trên máy hiện tại — 11/12/2026

Đã cập nhật application-service, notification-service và api-gateway sang image tag `interviews-20261211`. Cả ba container healthy; application `/health` và `/ready`, notification `/actuator/health` và gateway `/health` trả HTTP 200. Database Neon đã áp dụng migration V3. Tài khoản CDC hiện có được cấp SELECT trên hai bảng mới; publication được mở rộng, giữ nguyên slot, offset và các bảng cũ. Connector/task application-postgres-cdc RUNNING, hai topic interview đã tồn tại. Trước khi cập nhật connector chưa có dữ liệu interview nên không cần backfill.

Swagger đang chạy tại `http://localhost:3005/swagger-ui/index.html`, JSON tại `http://localhost:3005/v3/api-docs`; đã kiểm tra đủ 12 operation phỏng vấn và response JSON thành công. Gateway giữ cổng localhost:3000; application giữ cả localhost:3005 và cổng LAN đã có. Email dùng SMTP hiện tại, FRONTEND_URL riêng của notification là `https://talentai.me` để tạo deep link hợp lệ.

Cấu hình bổ sung cho lần triển khai này nằm ở `.tmp/interviews-runtime.override.yml`, dùng cùng các file Compose runtime đang có. Khi khởi động lại stack trên máy này cần giữ file override đó ở cuối danh sách `-f` để tiếp tục dùng image mới; các image cũ được giữ lại. Kết nối frontend thật với version/revision vẫn là bước tích hợp riêng.

### Giao diện email phỏng vấn

Email mời, cập nhật và hủy lịch dùng chữ trắng trên nền đen mặc định, giữ bố cục mobile và điểm nhấn tím. Logo được lấy từ `company_logo_url` của event hoặc API công ty công khai qua `COMPANY_SERVICE_URL` (mặc định `http://company-service:3003`); tra cứu ảnh có timeout và không chặn gửi thông báo khi thất bại. Không có logo thì chỉ hiện tên công ty. Email hủy hiển thị lý do, không có nút tham gia hoặc xác nhận. Ứng dụng email có thể chặn tải ảnh bên ngoài theo cài đặt của người nhận.

## API và xác thực

Tất cả đường dẫn dưới đây có prefix `/api/v1`. Dùng `Authorization: Bearer <access-token>`. BFF web tiếp tục chịu trách nhiệm cookie/CSRF và chuyển tiếp Bearer; service không chuyển sang cookie authentication.

| Method | Path | Chức năng |
|---|---|---|
| POST | `/recruiter/interviews` | Tạo nháp hoặc tạo và gửi ngay |
| GET | `/recruiter/interviews` | Danh sách trong công ty |
| GET | `/recruiter/interviews/{interviewId}` | Chi tiết dành cho recruiter |
| PATCH | `/recruiter/interviews/{interviewId}` | Sửa/đổi lịch |
| POST | `/recruiter/interviews/{interviewId}/send-invitation` | Gửi nháp hoặc gửi lại lời mời pending |
| POST | `/recruiter/interviews/{interviewId}/cancel` | Hủy với lý do |
| PUT | `/recruiter/interviews/{interviewId}/result` | Ghi hoặc sửa kết quả |
| GET | `/recruiter/applications/{applicationId}/interviews` | Tất cả vòng của hồ sơ |
| GET | `/recruiter/interviews/{interviewId}/history` | Audit trước/sau, chỉ recruiter |
| GET | `/candidate/interviews` | Lịch đã gửi của ứng viên hiện tại |
| GET | `/candidate/interviews/{interviewId}` | Chi tiết, không có ghi chú nội bộ |
| POST | `/candidate/interviews/{interviewId}/respond` | Xác nhận/từ chối phiên lời mời hiện tại |

Quyền: recruiter GET cần `application:read`, ghi cần `application:update`; `application:*` được chấp nhận. Candidate cần role CANDIDATE và `application:read` để xem/phản hồi lịch của mình. Đây là quyền đã có trong seed của role candidate; không yêu cầu `application:update` vốn chỉ dành cho recruiter trong RBAC hiện tại.

Không thuộc công ty/ứng viên hoặc là nháp chưa gửi cho candidate: trả 404. Recruiter được xác định công ty qua `ProfileGateway.ownCompany` đang có, không lấy companyId từ query/body.

Swagger runtime: `/swagger-ui/index.html`, `/v3/api-docs`; hai tag **Phỏng vấn - Nhà tuyển dụng** và **Phỏng vấn - Ứng viên**. Contract độc lập: `shared/contracts/interviews.openapi.json`, được xuất từ Swagger thật bằng `scripts/export_interview_contract.py` sau khi chạy test tích hợp.

Response nhóm này trả trực tiếp object hoặc `{items, meta}` theo contract phỏng vấn phía web, không bọc `{success,data}` như nhóm API applications cũ. API cũ giữ nguyên response. `page` bắt đầu từ 1; `pageSize` 1–100, `page` tối đa 10000. Các trường tùy chọn không có dữ liệu được bỏ khỏi JSON.

## Quy tắc trạng thái

| Loại | Giá trị |
|---|---|
| `invitationStatus` | `draft`, `pending`, `accepted`, `declined` |
| `status` | `scheduled`, `cancelled`, `completed` |
| `result` | `passed`, `failed`, `need_more` |

- Tạo lịch yêu cầu hồ sơ ở `shortlisted` hoặc `interview_scheduled`. Hồ sơ còn `reviewing` phải được recruiter chuyển sang `shortlisted` bằng API hiện có; không tự nhảy các bước pipeline.
- `sendInvitation` mặc định true. false tạo `draft`, không đổi bước hồ sơ, không giữ chỗ thời gian và không tạo thông báo. Candidate không nhìn thấy nháp.
- Gửi lần đầu: `pending`, `invitationRevision=1`; nếu hồ sơ đang shortlisted thì chuyển sang interview_scheduled trong cùng transaction. Vòng tiếp theo giữ bước hồ sơ.
- Gửi lại pending giữ revision, tăng version và tạo thông báo mới. Không cho gửi lại accepted/declined để âm thầm xóa phản hồi; cần đổi lịch để yêu cầu phản hồi mới.
- Sửa bản nháp vẫn là draft. Với lịch đã gửi, đổi giờ, ngày, timezone, vòng, hình thức, link hoặc địa chỉ tăng revision và đặt lại pending, xóa lý do từ chối ở bản hiện tại. Audit giữ nguyên phản hồi cũ.
- Chỉ sửa lời nhắn/người phỏng vấn giữ phản hồi và revision, nhưng vẫn thông báo nội dung mới. PATCH không đổi gì không ghi audit/event hay tăng version. Trường không truyền/null nghĩa là giữ nguyên; chuỗi rỗng dùng để xóa trường tùy chọn. Khi đổi mode, backend xóa link/địa chỉ không còn áp dụng.
- Chỉ pending, scheduled, chưa bắt đầu mới nhận phản hồi. Chỉ accepted/declined hợp lệ; lý do từ chối tùy chọn, tối đa 500 ký tự. Từ chối lời mời không từ chối/rút hồ sơ.
- Hủy yêu cầu lý do không rỗng, tối đa 500 ký tự. Không xóa lịch; không tự từ chối hồ sơ. Hủy nháp không thông báo.
- Kết quả chỉ được ghi cho buổi accepted, không cancelled, sau endTime. Việc gọi API ghi kết quả là thao tác xác nhận rõ ràng của recruiter; không có scheduler tự completed khi hết giờ.
- Ghi kết quả và status completed trong cùng transaction, giữ audit. Có thể sửa đánh giá với version mới. Không tự chuyển hồ sơ sang offered/rejected/hired, không gửi ghi chú đánh giá cho candidate.
- Hồ sơ withdrawn/rejected không được gửi/đổi/phản hồi hoặc ghi kết quả mới. Khi rút/từ chối/đã tuyển, các lịch scheduled chưa kết thúc được hủy cùng transaction và phát thông báo nếu đã gửi. Lịch quá giờ không bị tự chuyển completed; các buổi lịch sử vẫn được giữ lại.

`resultNote` chỉ có trong DTO recruiter và audit recruiter. Candidate dùng DTO khác, hoàn toàn không có thuộc tính này; business event/email cũng không chứa ghi chú hay kết quả đánh giá nội bộ. Trường `result` của lịch đã hoàn thành vẫn có thể xuất hiện trong candidate response theo contract hiện có; đây không phải quyết định tuyển dụng.

## Ví dụ thao tác

Tạo nháp:

```json
{
  "applicationId": "00000000-0000-4000-8000-000000000001",
  "round": "Vòng chuyên môn",
  "startTime": "2027-01-15T02:00:00Z",
  "endTime": "2027-01-15T03:00:00Z",
  "timezone": "Asia/Ho_Chi_Minh",
  "mode": "online",
  "meetingUrl": "https://meet.example.com/interview",
  "interviewers": ["Nguyễn Văn A", "HR"],
  "message": "Chuẩn bị CV và trao đổi về kinh nghiệm kế toán.",
  "sendInvitation": false
}
```

Gửi lời mời với `version` từ response vừa nhận:

```json
{"version": 0}
```

Candidate phản hồi bằng version và revision **của lịch đang hiển thị**:

```json
{"version": 1, "invitationRevision": 1, "response": "accepted"}
```

Đổi sang trực tiếp (ví dụ version hiện tại là 2):

```json
{"version": 2, "mode": "offline", "location": "Văn phòng công ty, tầng 3"}
```

Backend xóa meetingUrl, trả pending và revision mới. Frontend phải dùng response để cập nhật popup/danh sách; candidate phải xác nhận phiên mới.

Ghi kết quả sau khi buổi đã kết thúc, thay version bằng giá trị hiện tại:

```json
{"version": 4, "result": "need_more", "note": "Cần thêm vòng chuyên môn về thuế."}
```

Muốn vòng tiếp theo: POST lịch mới với cùng applicationId và tên vòng mới. Muốn offer/reject: gọi API cập nhật hồ sơ hiện có bằng **version của hồ sơ**, không dùng version của lịch.

## Đồng thời, retry và thời gian

- Mọi PATCH/send/cancel/respond/result yêu cầu `version`. Đây là phần bổ sung so với contract web cũ. Respond còn yêu cầu `invitationRevision`.
- Mọi command hỗ trợ header `Idempotency-Key`, tối đa 200 ký tự. Cùng actor + key + request trả response gốc, không gửi thêm thông báo. Dùng cùng key cho request khác trả 409. Khóa và response idempotency commit cùng nghiệp vụ; lỗi/rollback không giữ khóa đã dùng.
- Khi người dùng thực sự sửa nội dung/gửi lại lời nhắc, dùng key mới. Retry request không được tự tạo key mới.
- Version cũ trả `409 STALE_VERSION`; revision cũ trả `409 STALE_INVITATION` khi version hiện tại hợp lệ. Frontend tải lại, hiển thị lịch mới và để người dùng xác nhận lại; không tự retry chấp thuận.
- Các command cũ đọc hồ sơ để ghi nay khóa hàng hồ sơ `FOR UPDATE`. Command phỏng vấn cũng khóa hàng đó trước khi thay đổi, nên không thể gửi lịch dựa trên trạng thái hồ sơ cũ trong lúc rút/từ chối hồ sơ.
- Khóa advisory theo applicantId trong transaction bảo vệ việc kiểm tra giao thời gian giữa các hồ sơ/tin/công ty. Lịch scheduled có invitation pending/accepted chiếm chỗ; draft/declined/cancelled/completed không chiếm chỗ. Khoảng thời gian là `[start,end)`, hai buổi nối tiếp sát giờ không xung đột. Khi từ declined đổi sang pending, backend kiểm tra chỗ lại.
- Khi xung đột chỉ trả `INTERVIEW_TIME_CONFLICT`, không tiết lộ công ty/tin/lịch khác.
- `interviewers` hiện là danh sách tên theo contract, không có định danh nhân sự và lịch bận đáng tin cậy. Bản này bảo đảm chống trùng lịch **ứng viên**; chưa bảo đảm lịch bận của từng người phỏng vấn. Muốn bảo đảm cần bổ sung ID nhân sự và quyền tra cứu lịch của công ty.
- API nhận Instant ISO 8601 có offset/Z, lưu thời điểm UTC. `timezone` là IANA zone, mặc định Asia/Ho_Chi_Minh. Ngày bắt đầu phải ở tương lai; endTime > startTime. Online yêu cầu URL HTTP(S), offline yêu cầu địa chỉ.
- GET danh sách nhận `from`, `to` dạng YYYY-MM-DD và timezone; to bao gồm trọn ngày địa phương. Lịch giao với khoảng ngày được trả về, kể cả lịch qua nửa đêm. Có filter applicationId/jobId/status/invitationStatus. Elasticsearch dùng PIT/search_after để phân trang và lấy timeline, tránh giới hạn from+size 10.000.

## Lưu trữ, CDC và thông báo

Flyway `V3__interview_workflow.sql` chỉ tạo bảng mới: interviews, interview_history, interview_requests. Danh tính, thời gian, trạng thái, version có cột quan hệ để khóa/lọc; document JSONB giữ bản đầy đủ của value object. Audit giữ snapshot trước/sau, actor và phiên bản; không ghép các thay đổi lịch vào status_history của hồ sơ.

Command ghi PostgreSQL + audit + outbox trong một UnitOfWork; không ghi trực tiếp Elasticsearch. `InterviewAwareApplicationAudit` bổ sung xử lý khi đóng hồ sơ, giữ nguyên constructor và response của các use case ứng tuyển cũ. Không có HTTP/email call trong transaction ghi lịch; việc xác định công ty diễn ra trước transaction.

GET đọc hai index mới qua CDC:

```text
application.interviews       → application-cdc.application.interviews
                            → searchjob_interviews_v1
application.interview_history → application-cdc.application.interview_history
                            → searchjob_interview_history_v1
```

Cả hai bảng dùng REPLICA IDENTITY FULL. Projection lấy version theo WAL LSN, giữ tombstone khi xóa để event cũ không làm sống lại dữ liệu. Consumer chỉ commit sau khi projection thành công và retry khi lỗi, dùng cùng error policy của CQRS hiện tại. GET có eventual consistency: giữ command response để cập nhật UI ngay, rồi refresh sau khi projection bắt kịp. `/ready` kiểm tra thêm hai index mới; readiness không đồng nghĩa CDC đã bắt kịp.

Business event trên topic hiện có `searchjob.application.events`: interview.invited, interview.rescheduled, interview.cancelled, interview.responded. Envelope tuân theo base-event; schema nằm ở `shared/events/schemas/interview-events.schema.json`. Partition key là applicationId; consumer notification hiện có xử lý thêm các event này, không tạo một consumer cùng group chỉ xử lý riêng phỏng vấn.

Lời mời/cập nhật/hủy gửi candidate qua in_app_and_email. Phản hồi gửi in_app cho recruiter đã tạo lịch. Email sử dụng hàng đợi bền vững, idempotency và retry hiện có; các mail phỏng vấn được đánh dấu đến hạn ngay, không chờ cửa sổ digest 15 phút. Worker mặc định chạy mỗi 15 giây, cộng độ trễ Kafka/SMTP; API thành công không cam kết email đã tới inbox. Tùy chọn kênh của người dùng, danh sách email bị bounce và MAIL_ENABLED vẫn được tôn trọng. Bản gửi thành công không bị enqueue lại khi replay event.

Email có nội dung nhiều dòng đã escape HTML và deep link tuyệt đối theo `FRONTEND_URL`. Email đổi lịch hiển thị cả thông tin cũ và mới; email hủy chỉ rõ vòng và ngày giờ của buổi bị hủy. Candidate link về trang hồ sơ ứng tuyển đang có; recruiter link về trang chi tiết lịch. Backend không tạo link họp tự động hay gửi lời mời qua Google Calendar.

## Triển khai

1. Build/deploy application-service, notification-service và gateway từ code mới. Không reset database. Cho application-service chạy migration V3 trước khi cập nhật publication.
2. Chạy lại `infrastructure/debezium/prepare-application-cdc.sh` bằng tài khoản quản trị qua cơ chế `application-cdc-init` của stack hiện có. Script cấp SELECT cho hai bảng mới và cập nhật publication `application_cqrs`.
3. Đăng ký lại connector bằng `python infrastructure/debezium/register-application-cdc.py` với config mới có đủ bốn bảng. Không xóa replication slot hoặc reset offset của các bảng cũ.
4. Nếu đã tạo dữ liệu interview trong lúc connector cũ chưa theo dõi hai bảng mới, cần snapshot hai bảng mới hoặc dùng quy trình rebuild CDC được kiểm soát trước khi mở tính năng. Chỉ mở rộng table.include.list trên connector đã hoàn tất initial snapshot không bảo đảm dữ liệu tạo trước đó được backfill. Cách đơn giản cho lần đầu là cập nhật connector ngay sau migration, trước khi cho phép tạo lịch.
5. Xác nhận connector/task RUNNING, các topic interview có dữ liệu, hai index mới được khởi tạo, `/ready` UP và GET phản ánh command. Bảo vệ Elasticsearch nội bộ; document recruiter có thông tin riêng, không cho trình duyệt truy cập trực tiếp index.
6. Cấu hình SMTP_HOST/SMTP_PORT/SMTP_USER/SMTP_PASSWORD, MAIL_FROM, MAIL_ENABLED=true và FRONTEND_URL đúng domain giao diện. Compose đã chuyển tiếp FRONTEND_URL tới notification-service.
7. Nối BFF/frontend với nhóm API thật: chuyển tiếp Idempotency-Key, thêm version/revision, đọc response không envelope và phân trang từ 1. Gateway đã ưu tiên candidate/interviews sang application-service trước route candidate chung của profile-service.

Các biến index/topic mới có default, có thể override bằng APP_ELASTICSEARCH_INTERVIEWS_INDEX, APP_ELASTICSEARCH_INTERVIEW_HISTORY_INDEX, APP_CDC_INTERVIEWS_TOPIC, APP_CDC_INTERVIEW_HISTORY_TOPIC. Không thay các index/topic cũ.

## Kiểm thử

```powershell
# Từ repository root, Docker Desktop + JDK >=21 + Maven.
powershell -ExecutionPolicy Bypass -File tests/interviews/run-tests.ps1

# Unit/architecture/transport cũ; test phỏng vấn tích hợp tự skip khi chưa cấp QA URL.
cd services/application-service
mvn '-Dtest=!ApplicationApiIntegrationTests' test

# Notification, delivery retry/idempotency và template email.
cd ../notification-service
mvn test

# Bộ hồi quy CQRS đang có với PostgreSQL/Kafka/Debezium/Elasticsearch riêng.
cd ../..
powershell -ExecutionPolicy Bypass -File tests/cqrs/run-tests.ps1
```

Runner interviews tạo PostgreSQL/Elasticsearch QA riêng với port ngẫu nhiên, dọn container sau khi chạy. Test từ chối database không có tiền tố application_qa. Nó kiểm tra HTTP thật, Flyway/JPA/JDBC/transaction/khóa thật và Elasticsearch thật; envelope CDC được đẩy trực tiếp vào projector để kiểm thử mà không cần broker hay SMTP thật. Bộ hồi quy CQRS kiểm tra thêm đường truyền Kafka/Debezium của hồ sơ và luồng tạo/đổi/phản hồi lịch phỏng vấn. SMTP thật không được gọi trong test.

Các tình huống đã có test: draft riêng tư; gửi và chuyển bước atomic; phản hồi theo RBAC candidate hiện tại; đổi lịch và chặn revision cũ; từ chối/hủy không loại hồ sơ; kết quả sau buổi và ghi chú riêng tư; nhiều vòng; khác công ty/ứng viên; ngày địa phương qua nửa đêm/phân trang; tạo lịch đồng thời; retry đồng thời cùng key; rút/từ chối hồ sơ hủy lịch; rollback khi outbox lỗi; Swagger schemas; email giờ địa phương, escape HTML, không chờ digest và chống enqueue trùng.

Sau test tích hợp, chạy `python scripts/export_interview_contract.py` để cập nhật bản Swagger nhóm phỏng vấn từ `target/interviews.openapi.json`.

## Phần chưa nằm trong contract/bản này

Đề xuất khung giờ khác, đồng bộ lịch nhân sự/Google Calendar, tạo phòng họp tự động, no-show, nhắc trước giờ và gửi offer là các chức năng riêng. Không suy diễn no-show hoặc kết quả từ đồng hồ. Chưa bổ sung workflow quyết định tuyển dụng mới; tiếp tục dùng API application status hiện có với recruiter quyết định rõ ràng.
