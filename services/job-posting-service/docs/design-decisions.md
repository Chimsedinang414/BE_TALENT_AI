# Các lựa chọn thiết kế và trade off

Ngày 31/10/2026. Tài liệu giải thích các quyết định của bản REST hiện tại. Quyết định người dùng đã chốt vẫn giữ: publish trực tiếp, lương thương lượng, soft delete và saved jobs. Payment được tạm hoãn theo yêu cầu; không có kiểm tra quota hoặc quyền trả phí trong luồng publish.

## Ownership lấy từ Company Service

Mỗi request recruiter chuyển tiếp access token sang GET /api/v1/recruiter/company. Company Service tự xác định company của subject. Job Posting Service chỉ truy vấn job có companyId đã xác định; client không tự chọn công ty bằng body hay query.

Lựa chọn này tận dụng API Company đang có, không đọc database service khác và không phải lưu membership ở Job Posting. Đổi lại, quản lý tin phụ thuộc Company Service đang sẵn sàng, có thêm latency và hai service phải thống nhất JWT secret/claims. Hiện không cache ownership để tránh cho phép membership cũ sửa tin. Phương án gRPC/service token có xác nhận user hoặc membership projection cần contract và cơ chế thu hồi riêng; chưa thêm vào đợt REST này.

Tin khác công ty trả 404 thay vì 403 để hạn chế lộ sự tồn tại của tài nguyên. Điều này khiến FE không phân biệt được ID sai với thiếu ownership; đây là hành vi có chủ đích.

## Public visibility có thời hạn trong database

Không gọi Company REST cho từng item public. Publish/resume/sửa ACTIVE lưu kết quả VERIFIED vào jobs.company_visibility; worker kiểm tra lại công ty có tin ACTIVE/PAUSED còn hạn qua GET /api/v1/companies/{id}. Query public kiểm tra projection bằng EXISTS cùng status/deadline/soft delete, nên tổng số và phân trang không bị sai do lọc sau khi đọc một trang.

TTL mặc định 2 phút, worker mỗi 30 giây, một batch tối đa 100 công ty. Lỗi REST, response không hợp lệ hoặc không còn VERIFIED làm eligible=false; hết TTL thì query cũng tự ẩn. Worker ghi observedAt và không cho kết quả bắt đầu kiểm tra cũ hơn ghi đè lần kiểm tra mới. Không ghi lại projection từ GET.

Trade-off là consistency có độ trễ: công ty vừa mất xác minh có thể còn hiển thị đến TTL, cộng thời gian request đang thực hiện. Khi Company outage kéo dài hoặc nhiều hơn số công ty worker xử lý kịp, tin sẽ bị ẩn và availability giảm. Tránh được N+1 REST và giữ query thuần đọc, nhưng thêm bảng và maintenance worker. Không có event Company phù hợp hiện tại; sau này nên dùng event có version để giảm polling. Schema visibility chỉ là projection cục bộ, không phải nguồn sự thật của Company.

Nhiều instance có thể kiểm tra cùng một công ty; timestamp upsert ngăn kết quả cũ ghi đè kết quả mới nhưng không claim độc quyền HTTP request. Trade-off là có REST trùng khi scale ngang; nếu tải này đáng kể, cần cơ chế claim/lease hoặc consumer event, không tuyên bố polling hiện tại exactly once.

## PUT thay toàn bộ nội dung và optimistic locking

PUT dùng lại các field của create, thêm version bắt buộc. Field bị bỏ qua trong PUT được reset về null/default; skills được thay bằng danh sách mới. Không thêm PATCH vì cần phân biệt rõ omitted và explicit null, đặc biệt khi xóa salary/category; DTO hiện tại không biểu diễn sự khác biệt đó.

Version từ lần GET giúp phát hiện stale update trước khi sửa; @Version ở Hibernate phát hiện race sau khi đọc. Collection skills cập nhật theo chênh lệch ID, giữ entity khóa ghép còn dùng để tránh delete/reinsert cùng khóa trong một flush. updatedAt của parent được làm dirty cả khi chỉ đổi skills để version cũng tăng.

Đổi lại FE phải gửi đủ nội dung và reload khi 409. Hai lần PUT giống nhau vẫn có thể trả conflict do expected version cũ; mục tiêu là tránh ghi đè thay đổi người khác. Không tự retry mutation vì có thể che xung đột. Lựa chọn ETag/If-Match cũng hợp lệ nhưng hiện dùng version trong JSON để FE dễ triển khai và nhất quán với các service hiện có.

## Draft linh hoạt và publish trực tiếp

Draft có thể rỗng để hỗ trợ autosave/form chưa hoàn tất. Publish/resume và sửa ACTIVE yêu cầu nội dung bắt buộc, deadline tương lai, công ty VERIFIED và lương hợp lệ. Skills/benefits không bắt buộc. Chưa làm bước admin duyệt; đây là quyết định đã chốt, không phải tự bỏ qua một quy trình phê duyệt đang có.

Trade-off là schema phải cho phép nhiều cột null và luật bắt buộc phụ thuộc state phải được giữ trong service. Không áp NOT NULL chung cho title/category/deadline vì sẽ chặn draft. API không cho client tự set status/counter/audit. Việc bỏ payment hiện đồng nghĩa không giới hạn số tin publish; không được coi đây là quyền trả phí đã được xác thực.

## Vòng đời rõ ràng và trạng thái cuối

Chỉ publish DRAFT, pause ACTIVE, resume PAUSED, close ACTIVE/PAUSED. CLOSED/EXPIRED không sửa hoặc resume được; muốn đăng lại tạo draft mới. Điều này đơn giản hóa deadline, thống kê và sự kiện sau này, nhưng recruiter chưa có chức năng clone/reopen. Close lưu lý do và timestamp, resume giữ publishedAt lần đầu.

Tại deadline <= now, API coi tin EXPIRED dù worker chưa cập nhật DB. GET không ghi state. Worker cập nhật theo batch với SKIP LOCKED, trạng thái điều kiện và version=version+1 để nhiều instance không expire cùng tin hai lần; command đang dùng version cũ sẽ conflict. Java Clock chuẩn UTC microsecond phù hợp PostgreSQL, tránh khác biệt ở biên nanosecond.

Trade-off là có hai khái niệm persisted status và effective status; API recruiter và bộ lọc đã dùng effective status để nhất quán. Worker chỉ đồng bộ phần lưu trữ và audit. Chưa phát Kafka event cho expire/close; outbox sẽ được làm cùng giai đoạn event, không giả lập bảo đảm event delivery trong đợt này.

## Soft delete và idempotency

Delete đánh dấu isDeleted và deletedAt, không xóa row hay skills/saved rows. Public, recruiter read và saved list đều ẩn; DELETE lặp với row thuộc công ty mình vẫn 204. Chưa có API xem hoặc khôi phục tin đã xóa.

Ưu điểm là giữ dữ liệu audit và tham chiếu nội bộ, giảm nguy cơ mất dữ liệu. Đổi lại dữ liệu tiếp tục tăng, cần retention/purge policy trong tương lai; mọi query phải giữ predicate soft delete. Không dùng filter Hibernate toàn cục vì thao tác DELETE lặp cần truy cập row đã xóa có ownership rõ ràng.

## Search dùng PostgreSQL Specification

Query có điều kiện visibility và filter ở SQL, không lọc sau pagination. Keyword/location dùng LIKE literal không phân biệt hoa thường, escape ký tự wildcard; salary dùng inclusive overlap và bắt buộc cùng currency. Numeric salary filter loại negotiable vì khoảng tiền đó không có nghĩa chắc chắn để so sánh; muốn tìm tin thương lượng dùng filter riêng. Không tự quy đổi ngoại tệ.

Lựa chọn này giảm hạ tầng so với Elasticsearch và dễ bảo đảm consistency với CRUD. Trade-off là substring %keyword% thường không tận dụng B-tree, không có stemming/bỏ dấu/ranking; cần đo p95 trên dữ liệu thực trước khi tuyên bố đạt 200 ms. Có thể thêm pg_trgm/full-text và index theo query plan sau này. Không thêm index đắt đỏ theo suy đoán khi chưa đo.

Offset pagination giữ hợp đồng page/size dễ dùng cho FE; giới hạn size 100 và page 10000, sort allowlist, ID tie-breaker ổn định. Đổi lại trang sâu tốn chi phí và thay đổi đồng thời có thể làm trượt kết quả giữa trang; cần cursor khi có nhu cầu tải feed lớn. Không tuyên bố snapshot isolation giữa các request.

Public list dùng summary, detail dùng DTO nội dung đầy đủ; không lộ version/audit/closeReason. Recruiter list vẫn trả full DTO để quản lý form tiện hơn nhưng payload lớn hơn; danh sách này có thể chuyển sang summary riêng nếu FE không cần nội dung. Query recruiter page lấy associations trong một lượt theo ID sau khi phân trang, tránh collection fetch join làm phân trang trong memory. Public list và saved list không cần đọc skills.

## Saved jobs chống trùng bằng database

INSERT ON CONFLICT DO NOTHING cùng unique(user_id,job_post_id) cho phép các request đồng thời đều thành công với một row. Kiểm tra exists trước insert không đủ để xử lý race nên không dùng cách đó. POST trả 200 cả lần đầu và các lần lặp; DELETE trả 204 kể cả không có row.

Job phải public-visible tại thời điểm lưu. Trạng thái có thể đổi ngay sau kiểm tra, khi đó row vẫn tồn tại nhưng GET ẩn; đây là eventual visibility giữa hai transaction, không giữ lock job để tránh cản recruiter đóng tin. Row bị ẩn không tự xóa để job pause rồi resume có thể hiện lại; user vẫn bỏ lưu được qua DELETE. Chỉ đọc/xóa dữ liệu user từ JWT; không nhận userId client.

Trade-off của ON CONFLICT là phụ thuộc PostgreSQL, phù hợp database dự án đang dùng. Saved jobs hiện chỉ yêu cầu role CANDIDATE vì Auth chưa seed permission cho resource này. Nếu cần delegation/admin trong tương lai, phải bổ sung permission và policy có chủ đích.

## Health readiness và phạm vi nghiệm thu

/health chỉ kiểm tra process; /ready kiểm tra DB vì hầu hết API phụ thuộc DB. Company tắt không làm cả instance unready: public vẫn đọc được projection còn hạn, catalog vẫn dùng được, còn recruiter báo 503. Hai thread scheduling tách thời gian chờ refresh Company khỏi expiration, nhưng không giải quyết backlog vô hạn; TTL vẫn là rào chắn cuối.

Test dùng HTTP thật vào Spring và PostgreSQL thật; Company Service dùng HTTP stub để tái hiện VERIFIED, REJECTED và outage. Kết quả này xác nhận nội bộ REST và SQL, không thay thế chạy với Auth/Company thật, FE/BFF hoặc benchmark tải lớn. Payment được tạm hoãn; gRPC, Kafka/outbox, Docker và benchmark không được đánh dấu hoàn thành chỉ vì REST đã chạy.
