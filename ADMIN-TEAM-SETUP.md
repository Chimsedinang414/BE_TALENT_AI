# Chạy Admin sau khi lấy code từ Git

Không đưa `.env`, database dump, `tmp/`, JAR hoặc image riêng của một máy lên Git.
Bộ chạy chung dùng `docker-compose.admin-team.yml`, build source của chính checkout
và tạo database local mới trong project `talentai-admin-team`.

## Điều kiện source trước khi bàn giao

- Nhánh `feat/admin-local-integration` đã có bản sửa scheduler/WebSocket `f6122d3`.
- Cần có thay đổi upstream `0aae146` (CRUD địa điểm, route Gateway, migration V5
  và test). Khi viết tài liệu này, thay đổi đó **chưa được tích hợp vào nhánh**;
  đang chờ người dùng cho phép vì không tự pull/merge. Script khởi động kiểm tra
  controller và dừng rõ ràng nếu còn thiếu, không giả định API đã có.
- Các test Java Application/Profile/Jobs và unit-test-demo đang untracked là nhóm
  công việc riêng, không phải dependency chạy Admin và không bị xóa.

## Chuẩn bị trên máy người nhận

Cần Git, Docker Desktop với Linux containers và Docker Compose v2; khoảng 6 GB RAM
cho Docker và kết nối Internet cho lần tải image/dependency đầu. Java 21 và Maven
chạy trong Docker builder, không cần chép JAR hoặc cache Maven từ máy người gửi.

```powershell
git clone --branch feat/admin-local-integration https://github.com/Chimsedinang414/BE_TALENT_AI.git
cd BE_TALENT_AI
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start-admin-team.ps1
```

Nếu đã có checkout: review/commit các thay đổi riêng trước, sau đó cập nhật đúng
nhánh bằng quy trình Git của nhóm. Không reset/ghi đè working tree để lấy code.

Script tự tạo `.env.admin-team.local` với mật khẩu/JWT random riêng. Mở file tại
máy để xem `ADMIN_TEAM_EMAIL` và `ADMIN_TEAM_PASSWORD`; không gửi file lên Git.
Tài khoản được tạo bằng profile local-admin trên database mới. Chỉnh credential
trước lần khởi tạo đầu; sửa env sau đó không tự reset tài khoản trong database.

Gateway mặc định `http://localhost:8000`. Chỉ Gateway bind `127.0.0.1`; PostgreSQL,
MongoDB, Redis, Kafka và Java services không có cổng public. Các service dùng
network nội bộ; email/Firebase tắt, scheduler Jobs/Payment tắt. Không dùng stack
này cho production hoặc kết nối database chung.

Không chạy đồng thời stack riêng `talentai-admin-next` đang có trên máy cũ và stack
team trên cùng cổng 8000. Chuẩn bị env mà chưa khởi động:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start-admin-team.ps1 -PrepareOnly
```

## Chạy Frontend cùng bộ source đã tích hợp

Lấy nhánh `feat/admin-interface` của repo Frontend. Thiết lập `.env.local` từ
`.env.example`, giữ các mode của từng phân hệ đúng tài liệu Frontend và đặt:

```dotenv
BACKEND_API_URL=http://localhost:8000/api/v1
```

Không chép đè env của máy đã có cấu hình. Script `node scripts/set-backend.mjs local`
ở Frontend chỉ đổi URL Backend; nó không đặt toàn bộ mode của các phân hệ.

```powershell
npm.cmd ci
npm.cmd run dev -- --port 3100
```

Đăng nhập `/admin/login` bằng tài khoản trong `.env.admin-team.local` của máy đó.
Đăng xuất/đăng nhập lại khi đổi Backend; cookie của database cũ không dùng chung.

## Dữ liệu và giới hạn

Git cung cấp source/schema/contract; không đồng bộ 338 tài khoản, doanh nghiệp,
đơn hàng hoặc lịch sử của database test trên máy người gửi. Database mới có
schema và Admin local, các danh sách chưa có bản ghi sẽ trống. Không tạo số liệu
giả để lấp màn hình. Nếu nhóm cần cùng dataset demo, thống nhất cách cấp dữ liệu
test riêng; không commit dump chứa tài khoản, thông tin cá nhân hoặc mật khẩu.

Cloudinary/tài liệu upload cần cấu hình dịch vụ của nhóm nếu muốn nghiệm thu thao
tác đó. Thanh toán ngoài hệ thống không được kích hoạt với credential thật trong
stack cô lập. Đây là stack phục vụ các service Admin (Auth, Company, Jobs, Payment,
Notification); không phải full stack ứng viên/nhà tuyển dụng gồm Profile/Application/
AI/Subscription. Các API Backend còn thiếu trong audit vẫn là giới hạn nghiệp vụ.

## Bật/tắt sau lần đầu

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start-admin-team.ps1 -SkipBuild
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/stop-admin-team.ps1
```

Sau khi source Backend thay đổi, bỏ `-SkipBuild` để build lại. `stop` giữ nguyên
database/volume. Không dùng `down -v`, reset database hoặc import database của máy
khác để xử lý lỗi khởi động. Log có thể chứa thông tin tài khoản; không paste nguyên
env hoặc toàn bộ log vào tài liệu Git.

## Các file cần đưa vào commit cấu hình

- `docker-compose.admin-team.yml`
- `.env.admin-team.example` (chỉ template, không phải `.env.admin-team.local`)
- `infrastructure/docker/Dockerfile.admin-team` và `.dockerignore` tương ứng
- `infrastructure/scripts/admin-team-init.sh`
- `scripts/start-admin-team.ps1`, `scripts/stop-admin-team.ps1`
- `ADMIN-TEAM-SETUP.md`, README và REPOSITORY-HANDOFF được cập nhật
- Source/migration/test upstream địa điểm sau khi được cho phép tích hợp

Không tự stage/commit/push trong lượt chuẩn bị này. Không coi Compose config pass
là toàn bộ stack đã nghiệm thu; kết quả dựng database/build/smoke thực tế được ghi
riêng trong mục bàn giao mới nhất.

## Kết quả chuẩn bị ngày 03/12/2026

- PASS: Compose config, 10 service, build context tương đối trong Git; chỉ Gateway
  publish cổng localhost; secret team được sinh riêng và Git ignore.
- PASS_REAL_BACKEND: PostgreSQL mới tạo đủ 6 database/schema từ bootstrap upstream;
  không import dữ liệu từ Neon hoặc database test cũ.
- PASS_REAL_BACKEND: Docker build Auth từ source `f6122d3`, Flyway V1–V3 trên DB
  mới, khởi động healthy, tạo Admin có email đúng định dạng initializer và đăng nhập
  trả token theo contract `data.tokens`. Không ghi token/mật khẩu vào tài liệu.
- NOT_TESTED: build/start/smoke Company, Jobs, Payment, Notification và Gateway
  trong bộ team mới; không lấy kết quả stack private cũ làm kết quả cho bộ này.
- SOURCE_NOT_IN_BRANCH: API địa điểm của commit `0aae146`, đang chờ cho phép tích
  hợp. Vì vậy **chưa xác nhận pull về chạy hoàn chỉnh toàn bộ Admin**.
- Project kiểm tra `talentai-admin-team-check` đã dừng, giữ volume; Frontend3100
  và Gateway8000 vẫn tắt theo yêu cầu. Stack cũ không bị khởi động hoặc đổi cấu hình.
- Chưa stage, commit hoặc push các file bàn giao mới. Chưa pull/merge/cherry-pick
  hoặc chuyển branch. Source nghiệp vụ Backend hiện tại được giữ nguyên.
