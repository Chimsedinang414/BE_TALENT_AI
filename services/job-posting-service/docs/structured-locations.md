# Địa điểm có cấu trúc: frontend và ảnh hưởng liên service

## API cho frontend

Tất cả API dùng envelope `{code, message, data}` như các API Job hiện tại.

1. `GET /api/v1/job-locations`: danh sách tỉnh/thành phố cấp tỉnh, `type=PROVINCE`.
2. `GET /api/v1/job-locations?parentId=<id>`: các đơn vị con trực tiếp. Mỗi item gồm `id`, `code`, `name`, `type`, `parentId`. Tỉnh/thành trả các phường/xã trực thuộc (`type=WARD`); phường/xã không có cấp con.
3. Gửi `locations` khi POST/PUT `/api/v1/recruiter/jobs`. Ví dụ dùng ID từ snapshot được đóng gói; frontend phải lấy ID từ API, không hardcode hoặc suy ra từ mã hành chính:

```json
{
  "locations": [
    {
      "provinceId": 1000001,
      "wardId": 3000004,
      "addressLine": "123 Example"
    }
  ]
}
```

4. Lọc public: `GET /api/v1/jobs?provinceId=1000001&wardId=3000004&page=0&size=20`. Danh sách recruiter cũng hỗ trợ `provinceId`, `wardId`. Có thể chỉ lọc một cấp. Nhiều tham số kết hợp AND trên cùng một địa chỉ; job nhiều địa chỉ chỉ xuất hiện một lần. ID không tồn tại hoặc kết hợp không phù hợp trả trang rỗng; số âm/sai kiểu trả 400. Lọc tại SQL trước phân trang.
5. Response tạo/sửa, chi tiết public, danh sách public/recruiter và job lồng trong saved jobs đều thêm `locations`, gồm `provinceId`, `wardId`, `addressLine`. Trường chuỗi `location` vẫn dùng để hiển thị; tên từng đơn vị có trong API danh mục.

Mỗi job tối đa 20 địa chỉ. `provinceId` bắt buộc trong từng địa chỉ; các trường còn lại có thể bỏ qua. `addressLine` tối đa 500 ký tự. Backend kiểm tra ID tồn tại, đúng loại và quan hệ cha–con. Phường/xã phải trực thuộc tỉnh/thành đã chọn.

Frontend đổi tỉnh/thành phải xóa lựa chọn con rồi tải danh mục con. Có thể cache danh mục. Bộ lọc chuỗi `location` cũ vẫn hoạt động; nếu gửi đồng thời chuỗi và ID thì kết hợp AND.

## Tương thích cập nhật

- `locations` có phần tử: thay toàn bộ địa chỉ và tự tạo `location` từ địa chỉ chi tiết + tên đơn vị. Bỏ qua chuỗi `location` client gửi kèm.
- Bỏ qua hoặc gửi `locations: null` trên PUT: giữ địa chỉ có cấu trúc và chuỗi hiển thị của job đã có địa chỉ. Đây là ngoại lệ có chủ đích với PUT hiện tại, bảo vệ dữ liệu khi client cũ sửa các trường khác.
- `locations: []`: xóa địa chỉ có cấu trúc và dùng `location` chuỗi trong request. Publish/ACTIVE vẫn yêu cầu chuỗi này không trống.
- Job chưa có địa chỉ có cấu trúc: client cũ vẫn gửi và tìm bằng `location` như trước. REMOTE giữ yêu cầu địa điểm hiện tại.

## Dữ liệu và rollout

- V5 tạo `jobs.locations`, `jobs.job_post_locations` và index từng cấp; mở rộng `job_posts.location` thành TEXT để chứa chuỗi hiển thị nhiều địa chỉ. Không sửa migration cũ.
- V6 đóng gói snapshot tải ngày 2026-11-05 từ [Province Open API v2](https://provinces.open-api.vn/): 34 tỉnh/thành và 3321 phường/xã. Đây là nguồn cộng đồng; rà soát theo nguồn địa giới dự án chấp nhận khi triển khai thực tế. Snapshot không cam kết phản ánh thay đổi sau ngày tải. SHA256 nguồn nằm trong V6. Runtime không gọi API ngoài.
- Snapshot, schema, API và bộ lọc chỉ hỗ trợ hai cấp tỉnh/thành → phường/xã (`PROVINCE`, `WARD`).
- `id` là khóa Job Service, khác `code` nguồn và `company.locations.id`. Công thức ID chỉ phục vụ import; frontend lấy ID từ API. Không dùng ID thay thế giữa các service.
- `scripts/generate-location-seed.py` tạo seed ban đầu từ JSON v2; mở file ở chế độ tạo mới để tránh ghi đè. Đợt cập nhật danh mục sau phải dùng migration mới với mapping/upsert được rà soát; không chạy lại INSERT seed trên danh mục đã tồn tại. Không đổi ID/xóa đơn vị được job tham chiếu khi chưa chuyển dữ liệu.
- Không tự đoán mã từ chuỗi cũ. Job cũ trả `locations: []` và không khớp bộ lọc ID tới khi recruiter cập nhật hoặc có backfill được xác nhận. Bộ lọc chuỗi vẫn tìm được job cũ.
- Chạy Flyway bằng schema owner/migration role. Nếu migration role khác runtime role, cấp SELECT trên `jobs.locations` và SELECT/INSERT/UPDATE/DELETE trên `jobs.job_post_locations` cho `svc_jobs`, hoặc cấu hình default privileges phù hợp. Bảng mới không cần sequence.
- V7 bỏ cột/index `district_id`, chuyển phường/xã đang thuộc quận/huyện lên tỉnh/thành rồi xóa danh mục quận/huyện. Giữ nguyên ID tỉnh/phường và chuỗi hiển thị cũ. Frontend bỏ trường và query `districtId`; địa chỉ chỉ còn `provinceId`, `wardId`, `addressLine`.
- Thứ tự: quyền/migration V5–V7 → Job Service → gateway/BFF → frontend. Thay đổi này chưa cập nhật database production.

## Ảnh hưởng tới service khác

| Thành phần | Ảnh hưởng và hành động |
|---|---|
| Job Service | Thêm bảng/index, validation, API danh mục, bộ lọc ID và trường response. Danh sách tải địa chỉ theo lô, tối đa một query thêm mỗi trang (size tối đa 100). Không JOIN collection vào query phân trang chính. |
| Company Service | Không đổi schema/API. `/api/v1/locations` và `locationId` công ty vẫn hoạt động. Không FK hoặc đọc DB chéo service. Đồng nhất địa giới sau này cần mapping riêng. |
| Profile Service | Giữ `location` chuỗi trong profile/experience. Chưa tự so khớp mã địa giới ứng viên và job; muốn matching theo vị trí cần contract/mapping riêng. |
| Auth Service | Không đổi JWT/role/permission. Danh mục mới GET public; POST/PUT job giữ quyền hiện tại. |
| Application Service / gRPC dự kiến | Giữ `location` field 5 trong `shared/proto/job_service.proto`. Không đổi field number/kiểu. Application Service chưa có implementation trong repo, chưa kiểm chứng tích hợp thực. Khi cần mã địa giới trong snapshot, thêm field mới tương thích proto. |
| AI Matching / search index / recommendation dự kiến | Có thể tiếp tục dùng chuỗi `location`. Muốn lọc/xếp hạng theo mã cần bổ sung consumer/index và reindex. Repo chưa có implementation để kiểm chứng; consumer JSON nghiêm ngặt ngoài repo cần cập nhật schema nhận trường mới. |
| Kafka / Notification dự kiến | Event contract giữ `location` chuỗi. Job Service REST chưa phát Kafka/outbox, nên chưa truyền mã qua event. Khi triển khai phải thêm trường và kiểm tra consumer tương ứng. |
| Gateway/BFF/Frontend | Route GET `/api/v1/job-locations` tới Job Service, tránh nhầm Company `/api/v1/locations`; chuyển tiếp query ID và bổ sung kiểu `locations`. Gateway repo hiện là skeleton, chưa kiểm chứng route thực tế. BFF có validation response nghiêm ngặt cần nhận trường mới. |

Contract chuẩn: `contracts/openapi.yaml`; bản sao: `docs/openapi.yaml`; generator: `docs/generate_openapi.py`. Giữ protobuf/event schema vì các contract đó vẫn dùng chuỗi hiển thị.

## Kiểm chứng

30 test Job Service chạy thành công trên PostgreSQL test riêng: gồm validation nested/type/quan hệ địa giới, danh mục, publish, lọc tỉnh/phường, nhiều địa chỉ không trùng tổng số/phân trang, điều kiện không khớp cùng địa chỉ, saved jobs, client cũ và xóa địa chỉ rõ ràng. Đã kiểm tra nâng cấp từ V4 lên V6 và chạy thêm context test thành công trên database mới để xác nhận V1–V6 từ đầu. Hibernate statistics kiểm tra trang 2 và 4 tin: public tối đa 3 query, recruiter tối đa 4 query, bao gồm batch địa chỉ. Không suy ra SLA độ trễ từ số query. Company Service được stub trong test; chưa chạy tích hợp frontend/gateway/service thật.
