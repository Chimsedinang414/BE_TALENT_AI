# Bàn giao repository và cấu hình local — 2026-11-29

> Bổ sung 03/12/2026: bộ chạy Admin cho máy mới đang được chuẩn bị tại [ADMIN-TEAM-SETUP.md](ADMIN-TEAM-SETUP.md). Compose độc lập build từ source Git và tạo PostgreSQL/Mongo/Redis/Kafka riêng, không đọc `.env` gốc hoặc dùng image trong `tmp`. Đã kiểm tra database trắng và Auth build/đăng nhập thật; chưa nghiệm thu toàn bộ 10 service. Source địa điểm upstream `0aae146` còn thiếu trên nhánh `feat/admin-local-integration`, chờ người dùng cho phép tích hợp. Chưa stage/commit/push bộ mới; Frontend và stack demo cũ giữ tắt, project kiểm tra mới cũng đã dừng.

> Cập nhật 01/12/2026: đã fetch và đưa main/2de0d1b vào working tree trên nhánh feat/admin-local-integration bằng merge --no-commit. Xung đột đã xử lý; chưa tạo merge commit/push. **tmp/admin-runtime-20261201 đang chứa môi trường Admin test hoạt động, không dọn thư mục này.** Xem mục đồng bộ mới nhất ở cuối file.

Rà soát trên backend `main/b55266b` và frontend `feat/admin-interface/74f8d82`,
cùng các thay đổi local. Tài liệu này phân loại file để nhóm theo dõi tiến độ;
không phải xác nhận tất cả thay đổi đã được review hoặc mọi chức năng đã hoàn thành.
Không tự commit/push, không thay đổi index Git hoặc xóa database. Đợt phân loại
ban đầu không xóa file; đợt dọn báo cáo theo yêu cầu sau đó được ghi riêng bên dưới.

## Các file môi trường — cập nhật 2026-11-30

Sau khi dọn, root backend chỉ còn 4 file môi trường. Không thay đổi giá trị của
3 file runtime/test; không gọi API ghi hoặc chỉnh sửa database trong đợt dọn này.

| File | Vai trò | Xử lý |
| --- | --- | --- |
| `.env` | DB, JWT, gateway và cấu hình runtime | Giữ local, không commit |
| `.env.admin.local` | Email/mật khẩu Admin dev, được Compose/script sử dụng | Giữ local; sửa file không tự đồng bộ tài khoản trong database |
| `.env.admin-test.local` | Tài khoản và ID fixture để chạy lại test | Giữ local, tránh tạo trùng dữ liệu test do xóa state |
| `.env.example` | Một template chung cho full stack và Admin | Commit; đã gộp các biến Admin bắt buộc, không có secret |

Đã xóa `.env.backup`, `.env.backup-20261127-181810` và
`.env.backup-20261127-182608-recovery` vì không được runtime/script sử dụng.
`.env.admin.example` đã gộp vào `.env.example` rồi xóa. `.env.admin.next.local`
đã được xóa ở bước trước; nếu VS Code còn tab thì đóng tab, không lưu lại file đó.

Template mặc định gateway 8000 và frontend 3100. Script start-admin chọn Compose
Admin bằng `-f`, nên không bị các biến AI bắt buộc của full stack chặn. Nếu muốn
dùng lệnh docker compose không kèm `-f`, đặt COMPOSE_FILE=docker-compose.admin.yml
trong `.env`. Không đưa biến này vào chế độ full stack nếu muốn chạy toàn bộ service.

Template `services/application-service/.env.example` vẫn giữ vì service chạy độc
lập có loader/tên biến riêng. Frontend vẫn có `.env.local` riêng (không commit)
và `.env.example` riêng (commit), không gộp cấu hình hai ứng dụng khác nhau.

Các kết quả kiểm thử của đợt 29/11 bên dưới là lịch sử trước khi gộp template.

## Những file cần chia sẻ

- Giữ source `services/`, `gateway/`, `shared/`, contract và migration; mỗi service
  có POM/config/Dockerfile riêng nên không gộp các file trùng tên giữa các module.
- Đưa các sửa lỗi và test Admin đi cùng nhau: initializer local-admin, xác minh/
  tài liệu/ngành nghề, gateway test, `docker-compose.admin.yml`, Dockerfile.admin
  và `.dockerignore`, script start/configure/check cùng README.
- Giữ Java test tại `services/<service>/src/test/`. Các test profile/application/
  jobs và bộ `unit-test-demo` là nhóm công việc riêng, nên review và commit riêng
  nếu không thuộc thay đổi Admin. Không bỏ test gốc vì thấy có bản sao demo.
- `unit-test-demo/README.md`, `SOURCE-MAP.md`, `data/`, `scripts/`, `tests/` và
  `run-tests.ps1` phục vụ demo 60 test; snapshot được runner kiểm tra hash. Bản sao
  test ở đây có chủ đích, không phải Java source Maven biên dịch.
- Hai PEM test localhost được `.gitignore` cho phép có chủ đích; test gRPC tham
  chiếu chúng. Không xóa test key/cert chỉ vì đuôi `.pem`.
- Frontend cần source/BFF/UI/schema, OpenAPI + example + generated types, config,
  `package.json` và `package-lock.json`, unit/integration test, README và các docs
  Admin. Không xóa mock adapter: những khu vực chưa có backend còn cần preview.

## File tạm, bản sao và tài liệu

| Nhóm | Có cần chạy ứng dụng? | Khuyến nghị |
| --- | --- | --- |
| Backend `tmp/` | Một số thư mục đang phục vụ môi trường test | Đã dọn snapshot/script cũ ra archive ngày 03/12/2026. Giữ các thư mục runtime và build context được liệt kê ở mục mới nhất; không xóa toàn bộ tmp và không đưa lên Git |
| Backend `unit-test-demo/results/` | Không, runner tự sinh | Đã ignore; giữ một bộ bằng chứng cần nộp ở nơi lưu trữ riêng, không commit mọi lần chạy |
| `node_modules/`, `target/`, `dist/`, `.next/`, `.next-e2e/`, coverage, `test-results/`, log, cache, `__pycache__/`, `.tsbuildinfo` | Cần một số file để chạy tại máy nhưng tái tạo được | Không commit; chưa xóa để tránh ảnh hưởng phiên đang chạy hoặc mất dependency cache offline |
| Frontend `next-env.d.ts` | Next.js sinh lại | Đang ignore, không sửa tay |
| Frontend `src/lib/api/generated/schema.d.ts` | Có | Phải commit; sinh bằng `gen:api`, CI so sánh file này. Không đánh đồng mọi file generated với file rác |
| Frontend `public/` | Có, UI tham chiếu | Giữ ảnh/logo đang dùng; không xóa ảnh chỉ vì kích thước lớn |
| Frontend `artifacts/talentai-recruiter-ui.zip` | Không | Đã lưu ngoài repo ngày 03/12/2026 cùng hai file mô tả gói; ba file xóa khỏi working tree Frontend chờ người dùng commit |
| Frontend `reviews/`, `.agent/`, `.agents/` | Không phải runtime | Tài liệu/quy tắc nhóm đã tracked; giữ nguyên, không gộp/xóa các skill chỉ vì có nội dung giống nhau |
| Backend `BaoCao_PBL6_TalentAI/`, `docs/arc42/` | Không phải runtime | Hai thư mục đã không còn khi kiểm tra dọn báo cáo. Đã xóa các script/ảnh báo cáo còn sót trong tmp theo yêu cầu; xem ghi nhận bên dưới |
| Backend `docs/` | Không phải runtime | `.gitignore` hiện ignore toàn bộ docs mới, nhưng 7 file cũ đã tracked vẫn được theo dõi. Không bỏ ignore toàn thư mục vì có nhiều báo cáo, bản xuất và lịch sử local; tài liệu bàn giao này đặt ở root để nhóm thấy |
| File khóa Office `~$*` | Không | Đã ignore; chỉ dọn sau khi đóng Word, không xóa tài liệu thật |

## Dọn file tạm báo cáo arc42/PBL6 — 2026-11-29

Theo yêu cầu xóa phần làm báo cáo cũ, đã dọn 20 file (1.649.597 byte):

- `tmp/pbl-media/`: 12 ảnh báo cáo.
- 6 script: `correct_arc42_ch3_ch4.ps1`, `create_deployment_diagram.py`,
  `final_doc_patch.ps1`, `final_doc_patch2.ps1`, `fix_doc.ps1`, `fix_intro.ps1`.
- 2 ảnh sơ đồ: `tmp/deployment_view.png`, `tmp/image1.png`.

Đã kiểm tra các đường dẫn nằm trong tmp, không có junction/symlink và không được
source/script chạy ứng dụng tham chiếu trước khi xóa. `docs/arc42/` và
`BaoCao_PBL6_TalentAI/` đã vắng mặt từ trước bước xóa này. Không xóa toàn bộ tmp:
các snapshot/kiểm thử API Admin, tài liệu tiến độ, cấu hình và source vẫn giữ lại.
Danh sách tên/hash file đã dọn ở local `tmp/repo-hygiene-20261129/deleted-report-files.json`;
đây không phải bản sao nội dung và không phục hồi được file đã xóa.

## Điểm cần xử lý về thông tin bí mật

1. `RealEmailSendTest.java` đã chứa mật khẩu SMTP trùng cấu hình local. Đã thay
   literal bằng `SMTP_TEST_USERNAME`, `SMTP_TEST_PASSWORD`, `SMTP_TEST_RECIPIENT`;
   test vẫn `@Disabled`, không gửi email. **Chủ tài khoản cần thu hồi/đổi app
   password đã lộ**. Sửa source không xóa bản cũ trong lịch sử Git. Không tự rewrite
   lịch sử nhóm; nếu cần, thống nhất kế hoạch với người quản lý repository.
2. JWT local đang trùng literal dùng trong config/test đã tracked. Những literal
   này không còn là bí mật; cần tạo khóa local mới và đồng bộ các service trong
   một đợt riêng vì sẽ làm phiên cũ mất hiệu lực. Chưa đổi JWT hoặc restart service.
3. Cấu hình còn có default DB/Redis/JWT và khóa sandbox công khai từ trước. Không
   dùng default cho production; template đã để trống khóa nhà cung cấp. Không kết
   luận tất cả chuỗi giống password trong fixture là credential thật.
4. Không phát hiện file `.env` runtime đang tracked hoặc commit `.env` runtime
   trong các ref local đã kiểm tra. Không đồng nghĩa lịch sử mọi remote/secret
   bên ngoài đã sạch. Trước push vẫn cần review diff theo tên file và nội dung.
5. Quét ZIP/DOCX đọc được không thấy khớp các secret local dài đã chọn hoặc file
   `.env` bị đóng gói. Không giải mã PDF/DOC cũ hay file nhị phân khác, nên chưa
   nghiệm thu các báo cáo nhị phân là an toàn để công khai.

## Chạy trên máy thành viên mới

Chỉ copy template khi chưa có `.env`. Không dùng lệnh copy này trên máy đang chạy:

```powershell
cd 'E:\PBL_Backend\BE_TALENT_AI'
if (!(Test-Path -LiteralPath .env)) { Copy-Item -LiteralPath .env.example -Destination .env }
# Điền DB phát triển, JWT và Redis qua kênh riêng; không gửi secret qua commit.
.\scripts\start-admin.ps1
```

Script tạo Admin dev riêng cho máy mới. Nếu dùng chung database, nhóm thống nhất
tài khoản/quyền và secret qua kênh riêng, không commit file tài khoản. Với frontend
chạy script `configure-admin-frontend.ps1 -FrontendPath '<đường dẫn talentai-web>'`
rồi chạy `npm.cmd run dev -- --port 3100` tại frontend. Các kiểm tra trình duyệt
Admin cần biến `TALENTAI_ADMIN_ENV_FILE` trỏ tới file riêng; không cần commit file đó.

## Kiểm tra đã chạy trong đợt phân loại file

- PASS: `.gitignore` chặn runtime env, backup, `tmp/` và `unit-test-demo/results/`;
  vẫn cho phép hai template root và template Application. Không xóa file.
- PASS: hash của cả 6 file cấu hình/backup backend và frontend `.env.local`
  không đổi. Không có lệnh stage/commit/push hoặc thay index trong đợt này.
- PASS: 14 biến bắt buộc của Admin Compose đều có trong `.env.admin.example`.
  `docker compose config --quiet` kiểm tra bằng file env giả riêng, không kết nối
  database/nhà cung cấp hoặc khởi động lại container.
- PASS: Maven offline biên dịch test Notification đã bỏ credential; kết quả
  **1 test SKIPPED, 0 failure/error**, do test gửi email vẫn Disabled. Không báo
  gửi email thật PASS và không gửi thư.
- PASS: frontend `typecheck`, `lint` (0 lỗi/10 warning cũ); `git diff --check`.
  Không chạy lại toàn bộ unit/integration/build vì frontend chỉ đổi docs/ignore.
- Trước cập nhật ignore: backend có 821 untracked candidate; sau có 142 (bao gồm
  file hygiene mới). Các file còn lại phần lớn là source/test, báo cáo và demo
  cần review theo nhóm, không phải đều được phép xóa.
- Có CSV phân loại từng file ở local `tmp/repo-hygiene-20261129/` (backend và
  frontend), chỉ gồm tên/kích thước/trạng thái/khuyến nghị. Cache/build/dependency
  đã biết được bỏ khỏi quét nội dung. Không commit cả thư mục tmp để chia sẻ CSV.

## Đưa thay đổi lên Git

- Backend đang có **10 file đã stage từ trước**, một số còn có sửa unstaged.
  Đợt rà soát không thay index. Review cả `git diff` và `git diff --cached` trước
  khi commit; không dùng `git add .` để gom cả báo cáo/demo và công việc khác.
- Nên tách: (1) cấu hình local + sửa lỗi backend và test đi kèm; (2) tích hợp Admin
  frontend + contract/test/docs; (3) test demo/báo cáo nếu nhóm muốn chia sẻ.
- Ví dụ stage nhóm hygiene mới ở backend (không tự stage toàn bộ source):

```powershell
git status --short
git add -- .gitignore .env.example REPOSITORY-HANDOFF.md
git add -- services/notification-service/src/test/java/com/searchjob/notification/service/RealEmailSendTest.java
git diff --cached --stat
```

Review source bằng IDE trước khi commit; `git diff` có thể hiển thị credential bị
xóa trong dòng cũ nên không dán diff đó lên chat. Chưa nên push backend trước khi
xử lý app password SMTP đã xuất hiện trong lịch sử. Không có commit/push tự động.

Các module Admin còn thiếu và điều kiện kiểm thử tài chính/pháp lý vẫn được ghi
trong frontend `docs/project-status.md` và `docs/admin-api-audit.md` để nhóm tiếp
tục ngày mai; không báo các phần đó đã hoàn thành.

## 2026-11-30 — Đồng bộ đăng nhập Admin local

- Nguyên nhân đăng nhập sai: `.env.admin.local` đã được sửa nhưng database vẫn
  lưu email và mật khẩu cũ. Bootstrap không tự đổi thông tin tài khoản đã có.
- Đã đổi email/mật khẩu của đúng tài khoản dev hiện có sang thông tin người dùng
  nhập trong file local, bằng một transaction có kiểm tra mật khẩu cũ. Giữ nguyên
  UUID, vai trò, trạng thái và tổng số tài khoản; không sửa Admin demo của nhóm.
  Thu hồi refresh token của tài khoản dev. Access token đã cấp có thể còn hiệu
  lực tới khi hết hạn; không khẳng định đã vô hiệu hóa tức thời mọi phiên.
- `LocalAdminInitializer` chấp nhận alias local ngắn khi tài khoản đã tồn tại,
  không ghi đè thông tin hay nâng quyền. Tạo tự động vẫn bắt buộc email tự sinh
  và mật khẩu mạnh; không tự tạo thêm tài khoản bằng alias ngắn.
- PASS: 7/7 unit test bootstrap; Maven package offline; build và recreate riêng
  Auth; 7 container healthy; đăng nhập thông tin mới qua Gateway/BFF HTTP 200,
  quyền ADMIN HTTP 200; thông tin đăng nhập cũ bị từ chối HTTP 401.
- Giữ nguyên `.env`, `.env.admin.local`, `.env.admin-test.local` trong đợt xử lý;
  không tạo thêm file môi trường ở gốc, không sửa frontend hay dữ liệu nghiệp vụ.
  Dùng `http://localhost:3100/admin/login` với thông tin trong `.env.admin.local`.

## 2026-11-30 — Chuẩn bị chia sẻ phần tích hợp Admin lên Git

- Theo yêu cầu mới của người dùng, gom 30 file cấu hình local, sửa lỗi backend,
  test Admin và tài liệu vào nhánh riêng `feat/admin-local-integration`. Không
  gom test/demo Application, Profile, Jobs và `unit-test-demo/` ngoài phạm vi.
- Đã fetch remote: `origin/main` là `2f70be1`, bản local dùng kiểm thử vẫn dựa
  trên `b55266b`. Không pull/merge code mới vào môi trường đang nghiệm thu; cần
  đối chiếu thay đổi trên main khi review/merge nhánh Admin.
- PASS trong lần chạy này: Auth bootstrap 7 test; Company 5 test; Gateway
  18 test/6 suite. Notification test gửi email: 1 SKIPPED do vẫn Disabled;
  không gửi email và không báo SMTP hoạt động thành công.
- Đã rà soát phạm vi staged và các dòng thêm mới theo secret local: không đưa
  credential mới vào commit. File env runtime/test, backup và tmp giữ local.
  Việc bỏ mật khẩu SMTP khỏi source không xóa lịch sử cũ hoặc thay thế việc
  chủ tài khoản thu hồi mật khẩu đã lộ; không rewrite lịch sử repository.


## Đồng bộ source main — 2026-12-01

Theo yêu cầu lấy code mới để tiếp tục nối API: đã `git fetch origin` và merge `origin/main` với `--no-commit --no-ff` vào nhánh hiện tại. Không reset/rebase/chuyển nhánh, không tạo commit hoặc push.

- HEAD trước merge: `b9eb118741ef3cf1fbca226f7419e6228caf9f4d`, nhánh `feat/admin-local-integration`.
- Main được lấy: `2de0d1b2ee15d3bea6f23a55829d4a40c314a57d` (207 commit lịch sử chưa có ở nhánh local, bao gồm merge commit).
- HEAD vẫn b9eb118 cho đến khi người dùng tạo merge commit. Nội dung main đã có trong working tree/index; `MERGE_HEAD` trỏ2de0d1b và không còn unmerged entry. Không chạy pull/merge lần nữa trước khi kết thúc merge hiện tại.
- Backup trước merge: `E:\PBL_Backend\BE_TALENT_AI\tmp\git-main-sync-20261201-145834`, đã ignore. Có bundle refs, patch commit local, zip28file untracked cùng3file env riêng và manifest SHA-256. Không đưa backup/env/bundle lên Git.
- 28file test/demo untracked và3file env giữ nguyên byte sau merge. Không đưa chúng vào index, không đổi Frontend source. Không chạy migration hoặc ghi dữ liệu nghiệp vụ vào DB gốc.

### Xử lý xung đột và giữ sửa lỗi local

8xung đột: `.env.example`, `.gitignore`, `README.md`, Auth `DataInitializer`, Company `CompanyRepository`, `CompanyDocumentService`, `IndustryService`, Notification `RealEmailSendTest`.

- Giữ nội dung/cấu hình mới của main và phần hướng dẫn Admin local; template có cả biến expiry cũ/mới cần tương thích. File `.env` thật không bị ghi đè. Giữ ignore file bí mật/tmp và ngrok mới.
- Auth initializer local và test chuyển từ entity/repository cũ sang domain model và persistence port mới; vẫn chỉ profile local-admin, không reset mật khẩu hoặc nâng quyền tài khoản hiện có. Đảm bảo RBAC seed chạy trước initializer.
- Company upload dùng application service/DocumentStorage mới, giữ sửa lỗi ở Cloudinary adapter: chỉ chấp nhận secure_url HTTPS, lỗi lưu trữ trả FILE_STORAGE_UNAVAILABLE, không lưu URL giả hoặc audit thành công.
- Giữ tổng hợp số doanh nghiệp/ngành theo một truy vấn; chuyển qua CompanyCommandStore/CompanyPersistenceAdapter để application không phụ thuộc JPA. Các test local đã tracked của commit b9eb118 được chuyển sang imports/constructor mới. Các test/demo chưa tracked giữ nguyên.
- Giữ RealEmailSendTest disabled, đọc credential từ env khi chạy manual; không gửi email trong đợt đồng bộ.
- Admin Compose chọn read-store PostgreSQL chính thức cho Company/Jobs, tắt CDC consumer của chế độ này và truyền Flyway URL/user/password rõ cho4dịch vụ. Không chạy Compose này trong lúc stack test riêng còn dùng cổng8000. Full-stack Compose và nghiệp vụ mới của main được giữ.
- Test tài liệu Gateway đọc hết HTTP response và đóng socket đúng thứ tự. Không bỏ assertion hoặc sửa logic production/security Gateway.

### API so với môi trường đang chạy

Main mới nhất vẫn là cùng commit2de0d1b đã dùng cho môi trường test riêng; nhánh `origin/feature/admin-company-suspend-restore` đã nằm trong main. Hash các controller Admin Users, Admin Jobs, Company và cấu hình gateway khớp snapshot đã nghiệm thu. Không phát hiện API Admin mới hơn snapshot đó trong lần fetch này.

Trong nhóm thay đổi so với source cũ:6endpoint Users +8endpoint Admin Jobs +2endpoint suspend/restore doanh nghiệp. Frontend đã nối14endpoint;2endpoint còn BACKEND_ONLY do chưa có form/nút tương ứng:

- PUT `/api/v1/admin/users/{id}/roles`: đổi quyền, cần bổ sung UI/BFF nếu nhóm quyết định mở chức năng.
- PATCH `/api/v1/admin/jobs/{id}/unhide`: mở ẩn HIDDEN→PAUSED, cần bổ sung nút/form/BFF; không tự đăng lại.

Location CRUD, bật/tắt ngành, bí danh/bật tắt kỹ năng, ghi chú xác minh hồ sơ, thống kê sâu/giám sát và liên kết xử lý báo cáo theo audit vẫn chưa có contract đầy đủ. Không tạo thêm API hoặc UI trong đợt đồng bộ source này.

### Kiểm tra sau merge

- Clean package Auth, Company, Jobs: PASS. Không triển khai lại image từ source vừa merge lên DB đang dùng.
- Auth33test PASS: initializer local, Admin User application/controller và kiến trúc.
- Company12test PASS: tài liệu thật/failure, số ngành, outbox, đình chỉ và compatibility/architecture. Spring context dùng H2 trong test resources, không dùng database thật.
- Jobs5test AdminJobService/architecture PASS trên bản xuất riêng của index đã merge, không trộn với28file test local chưa tracked. Tổng50test Java được chọn PASS; không tuyên bố toàn bộ microservice suite đã chạy.
- Gateway: `npm ci --ignore-scripts` đồng bộ lockfile. Cả40/40test,13suite PASS với `npm.cmd test -- --runInBand --testTimeout=15000`. Ngân sách mặc định5giây vẫn có1test docs timeout khi chạy toàn bộ (39/40); chạy riêng test docs2/2PASS. Không bỏ assertions, không đổi timeout trong source/config hoặc nới security. Giới hạn thời gian test local được ghi rõ, không tuyên bố command mặc định toàn bộ PASS.
- Compose Admin config --quiet PASS; các file cấu hình riêng và test chưa tracked kiểm tra lại SHA-256 PASS.
- Kiểm tra header/role qua BFF/Gateway trên runtime test hiện có: 10/10PASS; Admin users/jobs200, candidate403, login/CSRF/logout đúng. Đây là smoke trên image/runtime2de0d1b đang chạy, không phải khẳng định các image mới vừa build đã được deploy.
- Stack `talentai-admin-next` vẫn8service healthy, Gateway8000 health200 và Frontend3100 login200. Không đổi container/image/database của runtime test trong đợt lấy source.
- Whitespace: phần khác biệt tích hợp so với origin/main sạch. So với HEAD cũ, main có một dòng whitespace từ upstream ở ApplicationAccessPolicy.java; không chỉnh module Application ngoài phạm vi.
- Frontend không sửa source trong đợt merge, không chạy lại588unit/2browser test cũ; các số đó vẫn là kết quả đợt tích hợp trước.

### Kết thúc merge khi người dùng sẵn sàng

Source và các file xung đột đã được chuẩn bị trong index. Chưa tạo commit vì yêu cầu trước đó không tự commit/push. Sau khi review, người dùng kết thúc merge bằng:

~~~powershell
git status
git commit -m "merge: sync main and preserve local admin integration"
~~~

Lệnh này chỉ tạo merge commit local, không push. Giữ nguyên branch hiện tại. Không dùng reset --hard, clean -fd, down -v hoặc xóa volume. Không dọn tmp đang chứa runtime test/backup trước khi đã bàn giao môi trường khác.

<a id="admin-notifications-20261202"></a>
## Notification test local — 02/12/2026

Project `talentai-admin-next` hiện10 container healthy, bổ sung Notification/Mongo test riêng; Gateway8000, Next start3100. Mail/Firebase tắt, Notification/Mongo không publish port và chỉ ở mạng internal. Vẫn dùng `tmp/admin-runtime-20261201/compose.yml` với `runtime.env` private; không dùng Compose mặc định/Neon gốc, không xóa volume.

Source HEAD `de85f15` có bản sửa wiring local chưa commit: thêm NotificationSchedulingConfig, gán scheduler có qualifier trong WebSocketConnectionRegistry và broker heartbeat; thêm NotificationWebSocketStartupTest. Không thay API/DTO/nghiệp vụ thanh toán/thông báo;25 unit Backend PASS, loại trừ RealEmailSendTest. Image mới `talentai-admin-next-notification-service:local-20261202` chứa bản sửa này, digest trong manifest private. Source/image cũ không bị tự pull hoặc build lại.

Frontend mới có `/admin/notifications`, chuông, hộp thư và gửi in-app cho một tài khoản. Năm luồng đã qua Gateway/BFF/Mongo thật;201 chỉaccepted, preference tắt có thể không lưu. Không có lịch sử gửi toàn hệ thống hoặc STOMP bridge browser; không đưa token ra client. Xem docs/project-status.md và docs/admin-api-audit.md ở repo Frontend, mục02/12/2026.

Khởi động current private stack: `docker compose -p talentai-admin-next --env-file .\tmp\admin-runtime-20261201\runtime.env -f .\tmp\admin-runtime-20261201\compose.yml up -d --no-build --wait --wait-timeout 300`. Không commit env/helper/evidence/backup. Không commit/push/reset trong đợt này; các thay đổi test/demo cũ được bảo toàn.

<a id="admin-locations-20261202"></a>
## Demo Company location — 02/12/2026

Company/Gateway của test project `talentai-admin-next` đã chạy API location upstream `0aae146`, image tags `locations-0aae146`; source HEAD/branch và code nghiệp vụ đang mở giữ nguyên. Không pull/merge/commit/push. Config private vẫn `tmp/admin-runtime-20261201/compose.yml` và `runtime.env`, chỉ đổi hai image/build context;10container healthy, Gateway8000/Next start3100. Đã áp dụng riêng SQL V5 unique-name upstream trên Company test nội bộ vì runtime cũ tắt Flyway, backup trước khi sửa ba seed trùng chưa liên kết; sequence được tăng tới max ID để tạo không trùng. Không xóa hàng/volume/DB hoặc ghi VPS/Neon. Xem docs frontend mục admin-locations-20261202; evidence/config/dump trong tmp/admin-location-20261202 không commit.

## Dọn file tạm trước khi chia sẻ Git — 03/12/2026

- Source, BFF, hook/schema/adapter, contract và generated API types, toàn bộ test và fixture nghiệp vụ được giữ nguyên. Kiểm tra import TypeScript: cả 15 file source mới chưa tracked đều có nơi tham chiếu; không xóa vì nhầm là file rác. Các module thông báo dùng chung/BFF còn được code và test sử dụng dù đã gỡ màn hình Admin.
- Xóa cache `.next-e2e` không có server sử dụng (873,14 MiB). Chuyển 94 mục, khoảng 204,53 MiB, ra ngoài hai repo: ảnh/log/test-results, source snapshot, script điều tra/merge cũ, Swagger JSON tải về, output báo cáo tạm, kết quả unit-test-demo và ba file gói ZIP tuyển dụng cũ. Đây là lưu trữ local có thể khôi phục, không xóa bản sao dữ liệu. Giữ lịch sử `reviews/`, source của unit-test-demo và Java test chưa tracked.
- Nơi lưu riêng: `E:/PBL_Backend/TalentAI-local-archive/repo-cleanup-20261203/`; giữ cấu trúc `BE/` và `FE/`, có manifest thao tác. Một số bản sao private chứa cấu hình/tài khoản/dump, không đưa thư mục này lên Git. Bằng chứng cũ trỏ `tmp/<tên-lượt>` đã lưu theo cùng đường dẫn tương đối trong archive, trừ các thư mục runtime giữ tại chỗ.
- Các thư mục Backend `tmp/admin-runtime-20261201`, `tmp/admin-location-20261202`, `tmp/admin-notification-20261202`, `tmp/admin-complete-20261201` còn phục vụ Compose/build context/fixture/log và khôi phục môi trường, được bảo toàn. Không xóa toàn bộ tmp. Thư mục `tmp/repo-cleanup-20261202` là manifest/kiểm tra của lượt này, đã ignore. `.next` đang phục vụ Frontend và `node_modules`/JAR/cache Maven được giữ.
- Hash bảo toàn 4.131 file private/runtime/index (bỏ qua log có thể tăng khi server chạy); toàn bộ source/contract/test của cả hai repo giữ nguyên. `.env`, `.env.admin.local`, `.env.admin-test.local`, Frontend `.env.local` không đổi và vẫn Git ignore; `.env.example` giữ để nhóm cấu hình. Git index không bị stage/reset. Kiểm tra literal private không phát hiện giá trị mới được đưa vào file chia sẻ so với HEAD; các literal mặc định/test đã có trong HEAD không bị tự thay đổi. Đây không phải quét toàn bộ lịch sử Git.
- Typecheck, lint, contract lint và 83 file / 712 unit test PASS sau dọn. Lint còn 10 cảnh báo cũ; contract lint còn 4 cảnh báo cũ. Browser thật local: đăng nhập Admin, 5 API đọc (users, companies, jobs, industries, orders) và Dashboard desktop/mobile PASS; không ghi nghiệp vụ hoặc fallback mock. Không build lại vì source/contract không đổi; `.next` hiện tại được giữ, Frontend3100/Gateway8000 HTTP200.
- Không chỉnh nghiệp vụ Backend/Candidate/Recruiter, không chạy migration, không xóa database hoặc Docker volume, không commit/push/pull/merge hoặc chuyển branch.

### Chuẩn bị commit/push

Frontend cần đưa source/BFF, contract + examples + generated types, test, docs Admin, script chuyển môi trường và thay đổi `.gitignore` cùng ba file artifact đã xóa vào review. Backend còn sửa wiring Notification, test Java mới và `unit-test-demo/` của các lượt trước; đó là công việc thật, nên review/commit theo nhóm phù hợp, không bỏ chỉ vì đang untracked.

Ở từng repo, dùng `git status --short`, `git diff --stat`, `git diff --check`, `git ls-files --others --exclude-standard` để kiểm tra trước khi stage. `pull` lấy code về, `push` đưa commit lên remote. Chưa chạy lệnh nào trong hai việc đó ở lượt dọn này. Không dùng force-add `.env*`, `tmp`, archive, log hoặc output build. Máy khác tự cấu hình từ template; không copy database test/private env lên Git.
