# Job Posting REST API

Địa điểm có cấu trúc (05/11/2026): xem [hướng dẫn frontend, chuyển dữ liệu và ảnh hưởng liên service](structured-locations.md). API mới `GET /api/v1/job-locations`; create/update/response thêm `locations`; public/recruiter search thêm `provinceId`, `wardId`. Trường `location` cũ vẫn được hỗ trợ.

Cập nhật ngày 31/10/2026. Base URL local: `http://localhost:3004`. Hợp đồng chuẩn: root repo `contracts/openapi.yaml`; bản sao trong service: `docs/openapi.yaml`, tạo bởi `docs/generate_openapi.py`. Đợt này hoàn thiện REST API và tạm bỏ payment/quota. gRPC, Kafka/outbox và tích hợp FE thật thuộc các phần tiếp theo.

## Xác thực và quyền

Gửi `Authorization: Bearer <access-token>` cho API recruiter và saved jobs. Token phải có chữ ký đúng secret của Auth Service, hạn sử dụng, UUID subject và roles. Permission dùng đúng tên đã seed trong Auth Service:

| Nhóm thao tác | Role | Permission |
| --- | --- | --- |
| Tạo draft | RECRUITER | `job_post:create` hoặc `job_post:*` |
| Xem danh sách và chi tiết tin công ty | RECRUITER | `job_post:read` hoặc `job_post:*` |
| PUT và publish/pause/resume/close | RECRUITER | `job_post:update` hoặc `job_post:*` |
| Soft delete | RECRUITER | `job_post:delete` hoặc `job_post:*` |
| Saved jobs | CANDIDATE | Không yêu cầu permission riêng vì Auth chưa định nghĩa resource saved_job |
| Public jobs, danh mục, health và ready | Public | Không cần token; nếu gửi token thì token vẫn phải hợp lệ |

Mỗi request recruiter gọi Company Service `GET /api/v1/recruiter/company` bằng token của người gọi. `companyId` từ client không dùng để quyết định ownership. Tin khác công ty, tin đã xóa hoặc ID không tồn tại đều trả 404. Xem lựa chọn và trade-off trong [design-decisions.md](design-decisions.md).

## Danh sách 18 thao tác

| Method | Path | Kết quả thành công |
| --- | --- | --- |
| POST | `/api/v1/recruiter/jobs` | 201, tin DRAFT, header Location trỏ chi tiết recruiter |
| GET | `/api/v1/recruiter/jobs` | 200, danh sách tin công ty có phân trang/lọc |
| GET | `/api/v1/recruiter/jobs/{id}` | 200, chi tiết quản lý có version |
| PUT | `/api/v1/recruiter/jobs/{id}` | 200, thay toàn bộ nội dung và skills |
| DELETE | `/api/v1/recruiter/jobs/{id}?version=...` | 204, soft delete |
| POST | `/api/v1/recruiter/jobs/{id}/publish` | 200, DRAFT/REJECTED/PENDING_REVIEW cũ sang ACTIVE ngay, không chờ Admin duyệt |
| POST | `/api/v1/recruiter/jobs/{id}/pause` | 200, ACTIVE sang PAUSED |
| POST | `/api/v1/recruiter/jobs/{id}/resume` | 200, PAUSED sang ACTIVE |
| POST | `/api/v1/recruiter/jobs/{id}/close` | 200, ACTIVE/PAUSED sang CLOSED |
| GET | `/api/v1/jobs` | 200, tìm kiếm public có phân trang |
| GET | `/api/v1/jobs/{id}` | 200, chi tiết public kèm tên skills |
| GET | `/api/v1/saved-jobs` | 200, việc ứng viên đã lưu và hiện còn hiển thị |
| POST | `/api/v1/saved-jobs` | 200, lưu việc; lưu lặp vẫn 200 |
| DELETE | `/api/v1/saved-jobs?jobPostId=...` | 204, bỏ lưu; lặp vẫn 204 |
| GET | `/api/v1/job-categories` | 200, mảng category theo tên và ID |
| GET | `/api/v1/skills?q=java&page=0&size=20` | 200, skills theo tên và ID, có phân trang |
| GET | `/health` | 200, process liveness không kiểm tra dependency |
| GET | `/ready` | 200 nếu SELECT 1 thành công, 503 nếu DB không sẵn sàng |

## Tạo và sửa nội dung

Body `{}` hợp lệ để tạo draft. Nội dung dùng chung cho POST và PUT, nhưng PUT bắt buộc thêm `version` lấy từ lần GET gần nhất. PUT thay các field nội dung: field thiếu trở về null hoặc mặc định; `skillIds` thiếu trở về `[]`. Ngoại lệ: `locations` thiếu/null giữ địa chỉ có cấu trúc và chuỗi hiển thị hiện có; `locations: []` xóa địa chỉ có cấu trúc. Không dùng PUT như PATCH cho các field khác.

```json
{
  "version": 0,
  "title": "Backend Developer",
  "description": "Xây dựng dịch vụ backend",
  "requirements": "Java và PostgreSQL",
  "benefits": "Đào tạo và làm việc linh hoạt",
  "categoryId": 1,
  "skillIds": [1, 2],
  "salaryMin": 15000000,
  "salaryMax": 25000000,
  "salaryCurrency": "VND",
  "isSalaryNegotiable": false,
  "location": "Da Nang",
  "experienceLevel": "JUNIOR",
  "jobType": "FULL_TIME",
  "workMode": "HYBRID",
  "headCount": 2,
  "deadline": "2027-01-01T00:00:00Z"
}
```

Ví dụ trên dùng cho PUT; bỏ `version` khi tạo. Lấy category/skill ID từ API danh mục, không giả định ID của môi trường khác. `salaryCurrency` mặc định VND, `isSalaryNegotiable` mặc định false; hai field này và `skillIds` không nhận explicit null. Các field lạ như `companyId`, `status`, `createdBy`, `viewCount` bị bỏ qua.

Validation chung: title tối đa 200 ký tự; description/requirements/benefits tối đa 50000; location tối đa 500; tối đa 100 skill và không trùng; tiền không âm, min không vượt max; headcount dương; category/skills phải tồn tại; deadline tương lai nếu được gửi. Trường lỗi chuyển kiểu hoặc query có thể trả fieldErrors rỗng; lỗi validation nội dung có tên field khi xác định được.

## Publish và vòng đời

Tạo tin vẫn lưu bản nháp `DRAFT`. Khi nhà tuyển dụng gọi `publish`, tin hợp lệ chuyển thẳng sang `ACTIVE`, được công khai và nhận ứng tuyển mà không cần Admin duyệt. `publishedAt` được ghi tại lần đăng đầu tiên và giữ nguyên khi đăng lại hoặc resume. Với read store Elasticsearch, hiển thị tìm kiếm theo độ trễ đồng bộ CQRS hiện có.

Tin cũ ở `PENDING_REVIEW` hoặc `REJECTED` có thể gọi lại `publish` với version hiện tại và phải thỏa đầy đủ điều kiện đăng tin. Không tự động công khai các tin cũ khi triển khai. Tin `HIDDEN` hoặc đã xóa mềm không được phép đăng lại; Admin tiếp tục khóa/xóa tin vi phạm và xử lý báo cáo theo luồng kiểm duyệt.

Các command nhận `{"version": 1}`. Close cho phép thêm `reason` tối đa 500 ký tự; trống hoặc thiếu dùng `closed_by_recruiter`. Các command cần permission update, không phát sinh permission mới trong Auth Service.

Publish/resume yêu cầu company VERIFIED tại lần gọi REST hiện tại. Tin phải có title, description, requirements không trống; category, location, experienceLevel, jobType, workMode, headcount dương, deadline tương lai; nếu không thương lượng phải có đủ salaryMin/salaryMax. Benefits và danh sách skills có thể rỗng. Với lương thương lượng, có thể bỏ range; nếu gửi range thì vẫn phải không âm và đúng thứ tự.

```text
DRAFT / REJECTED / PENDING_REVIEW (cũ) -> ACTIVE
ACTIVE -> PAUSED / CLOSED / EXPIRED
PAUSED -> ACTIVE / CLOSED / EXPIRED
```

CLOSED và EXPIRED là trạng thái cuối; muốn đăng lại tạo draft mới. DRAFT/ACTIVE/PAUSED được sửa; sửa ACTIVE phải thỏa điều kiện publish và công ty vẫn VERIFIED. Pause/close/delete vẫn được phép với công ty chưa VERIFIED để recruiter có thể ngừng hoặc xóa tin. publishedAt giữ thời điểm publish đầu tiên khi resume. Close lưu closedAt và closeReason.

Tại `deadline <= now`, public và saved jobs ẩn tin ngay; recruiter thấy status EXPIRED ngay cả khi cột DB còn ACTIVE/PAUSED. GET không ghi DB. Worker expiration cập nhật tối đa 100 tin mỗi lượt, mỗi 30 giây mặc định, tăng version một lần. Hai worker dùng `FOR UPDATE SKIP LOCKED` để tránh cùng xử lý một tin. Java Clock dùng UTC với độ chính xác microsecond để thống nhất biên so sánh với PostgreSQL.

Mọi PUT/command/delete dùng expected version. Sai version trả 409 STALE_VERSION, race trong lúc flush trả 409 CONFLICT. FE cần GET lại và xử lý thay đổi; không tự retry mutation với version mới mà không xem dữ liệu. DELETE lặp với tin đã xóa thuộc công ty mình trả 204; ID chưa từng tồn tại hoặc thuộc công ty khác vẫn 404.

## Tìm kiếm và phân trang

Public search và recruiter list nhận `page` mặc định 0, tối đa 10000; `size` mặc định 20, từ 1 đến 100. `sort` có dạng `publishedAt,desc` mặc định; allowlist gồm createdAt, publishedAt, salaryMin, salaryMax, deadline với asc/desc. Luôn thêm jobPostId ASC để xử lý bằng nhau. PostgreSQL giữ quy tắc null ordering mặc định; draft có publishedAt null. Offset ổn định khi dữ liệu không đổi, không bảo đảm snapshot giữa các trang khi có mutation.

Các bộ lọc: keyword, categoryId, location, provinceId, provinceIds, wardId, wardIds, salaryMin, salaryMax, salaryCurrency, isSalaryNegotiable, experienceLevel, jobType, workMode, companyId. Recruiter list thêm status và luôn ràng buộc công ty thực của caller. `wardIds` nhận tham số lặp hoặc danh sách dấu phẩy; gộp OR với `wardId` cũ và kết hợp AND với nhóm tỉnh trên cùng địa chỉ. Xem [structured-locations.md](structured-locations.md) về ví dụ và giới hạn cache hiện tại.

- Keyword tìm substring không phân biệt hoa thường trong title hoặc description; location tìm substring tương tự. `%`, `_` và `\` được escape, không coi là wildcard do người dùng nhập. Không tìm full text, không bỏ dấu tiếng Việt.
- Salary dùng giao nhau hai khoảng, kể cả biên: job.salaryMax >= filter.salaryMin và job.salaryMin <= filter.salaryMax khi có từng đầu mút. Lọc tiền bắt buộc gửi salaryCurrency, loại tin thương lượng và không quy đổi tiền tệ. Có thể lọc riêng isSalaryNegotiable=true khi không lọc khoảng tiền.
- Public jobs must be ACTIVE, not deleted, before their deadline and have company eligibility=true. Verification has no TTL. Name or tax-code changes require approval again. Background synchronization updates eligibility from Company Service; failed requests preserve the last known status, so identity changes propagate after a successful synchronization.

Envelope danh sách:

```json
{"code":200,"message":"Success","data":{"items":[],"page":0,"size":20,"totalElements":0,"totalPages":0}}
```

Public list trả summary để giảm payload, không có nội dung dài hoặc trường quản lý. Public detail trả nội dung và skills `{skillId,skillName}`, không có version, audit hoặc closeReason. Recruiter list/detail trả JobPostResponse có nội dung, skills ID, version và thông tin vòng đời. Chi tiết schema/enum trong OpenAPI.

## Saved jobs

POST nhận `{"jobPostId":"<uuid>"}`. User chỉ lấy từ JWT. Unique(user_id,job_post_id) và INSERT ON CONFLICT DO NOTHING bảo đảm lưu đồng thời không tạo trùng; luôn trả 200 với `{jobPostId,saved:true}` khi job hợp lệ tại thời điểm kiểm tra. Job có thể đóng ngay sau kiểm tra; khi đó row lưu vẫn tồn tại nhưng bị ẩn trong GET.

GET nhận page/size, sắp xếp theo savedAt DESC và ID của bản ghi ASC. Mỗi item gồm `job` là public summary và `savedAt`. Tin paused/closed/expired/deleted hoặc công ty không đủ điều kiện bị ẩn; row không tự xóa. Tin pause rồi resume có thể xuất hiện lại. DELETE vẫn bỏ lưu được khi job đã ẩn và không ảnh hưởng user khác.

## Lỗi và giới hạn nghiệm thu

Lỗi gồm `error.code`, `message`, `timestamp`, `fieldErrors`. 400 VALIDATION_FAILED; 401 UNAUTHORIZED/INVALID_TOKEN; 403 FORBIDDEN/COMPANY_NOT_VERIFIED; 404 JOB_NOT_FOUND/COMPANY_NOT_FOUND; 409 STALE_VERSION/INVALID_JOB_TRANSITION/CONFLICT; 503 COMPANY_UNAVAILABLE. Health/readiness dùng body `{status}` riêng, không dùng envelope nghiệp vụ.

Test tích hợp sử dụng PostgreSQL thật và Company HTTP stub. Chưa xác nhận FE/BFF hoặc Auth/Company thật; chưa đo SLA search p95 200 ms ở 10000 tin. Payment, quota, event và gRPC chưa nằm trong bản REST này. Không có API tăng viewCount hoặc applicationCount vì chưa chốt nguồn counter; mọi GET giữ nguyên nguyên tắc chỉ đọc.


## Admin qu?n l? v? tr? vi?c l?m (24/11/2026)

Base path: `/api/v1/admin/job-categories`. T?t c? endpoint y?u c?u JWT c? role `ADMIN`.

| Method | Path | K?t qu? |
| --- | --- | --- |
| GET | `/` | 200; `data` l? PageResponse g?m items, page, size, totalElements, totalPages |
| GET | `/{id}` | 200; chi ti?t v? tr? |
| POST | `/` | 201; chi ti?t v? header Location |
| PUT | `/{id}` | 200; thay th? d? li?u v? tr? |
| DELETE | `/{id}` | 204; kh?ng c? body |

GET danh s?ch nh?n `q` (t?i ?a 100 k? t?, t?m chu?i con theo t?n, kh?ng ph?n bi?t hoa/th??ng),
`industryId` (ID d??ng), `isActive` (true/false), `page` (0..10000, m?c ??nh 0),
`size` (1..100, m?c ??nh 20). S?p x?p theo categoryName r?i categoryId.

Body POST/PUT:

```json
{
  "categoryName": "L?p tr?nh vi?n",
  "description": "Ph?t tri?n ph?n m?m",
  "industryId": null,
  "isActive": true
}
```

`categoryName` b?t bu?c, trim, kh?ng r?ng v? t?i ?a 100 k? t?; t?n duy nh?t kh?ng ph?n bi?t hoa/th??ng.
`description` t?y ch?n, t?i ?a 1000 k? t?. `industryId` l? ID ng?nh ngh? c?a **company-service**,
kh?ng ph?i parentId c?a m?t JobCategory kh?c. B? qua ho?c truy?n null ??u kh?ng c? cha; PUT null/b? qua g? cha c?.
`isActive` b? qua/null m?c ??nh true, d?ng cho checkbox cho ph?p ch?n trong bi?u m?u. PUT thay th? c? b?n ghi.

Response chi ti?t c? categoryId, categoryName, description, industryId, industryName, isActive.
T?n ng?nh ngh? ???c ??c t? company; danh s?ch ch? g?i company m?t l?n cho m?i trang c? li?n k?t cha.
N?u cha ?? b? x?a nh?ng s? ki?n ch?a ??n, industryName l? null; ID ???c g? sau khi x? l? s? ki?n.
Khi company kh?ng truy c?p ???c v? response c?n t?n ng?nh ngh?, tr? 503; t?o v? tr? kh?ng c? cha v?n ho?t ??ng.

Public GET `/api/v1/job-categories` v? `/api/v1/jobs/categories` ch? tr? v? tr? ?ang b?t, gi? c?u tr?c response c?.
Tin m?i/??i v? tr? ph?i ch?n v? tr? ?ang b?t; s?a tin c? th? gi? v? tr? c? ?? t?t.
T?t v? tr? kh?ng ?n tin ?? ??ng. Kh?ng x?a v? tr? ???c b?t k? tin n?o tham chi?u, k? c? tin ?? soft delete.

L?i: 400 VALIDATION_FAILED/INDUSTRY_NOT_FOUND; 401 UNAUTHORIZED; 403 FORBIDDEN;
404 CATEGORY_NOT_FOUND; 409 CATEGORY_ALREADY_EXISTS/CATEGORY_IN_USE/CONFLICT;
503 COMPANY_UNAVAILABLE. Database constraint b?o v? c? tr??ng h?p t?o tr?ng ??ng th?i.
Cache danh m?c v? t?m vi?c ???c x?a sau khi transaction ghi th?nh c?ng.

Ng?nh ngh? cha d?ng l?i CRUD `/api/v1/admin/industries` ? company-service v? danh s?ch
`GET /api/v1/industries` cho dropdown, bao g?m c? ng?nh ngh? ch?a c? c?ng ty s? d?ng.
Khi x?a cha th?nh c?ng, company ghi `company.industry_deleted` v?o outbox c?ng transaction.
Job-posting nh?n s? ki?n qua Kafka r?i ??a industryId c?a c?c v? tr? li?n quan v? null, kh?ng x?a v? tr?.
S? ki?n c? th? ???c giao l?i; x? l? l?p an to?n. Tombstone v? kh?a theo ng?nh ngh? ng?n g?n l?i cha ?? x?a.
