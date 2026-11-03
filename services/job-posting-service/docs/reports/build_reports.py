"""Build the Vietnamese implementation reports using the packaged Python runtime."""
from pathlib import Path
from docx import Document
from docx.shared import Cm, Pt, RGBColor
from zipfile import ZipFile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
REPORTS = [
    (
        "00_baseline_va_hop_dong_api.docx",
        "Báo cáo giai đoạn 0",
        "Baseline và hợp đồng API tạo bản nháp",
        "Đã xác minh build và bổ sung hợp đồng cho API tạo draft. Đây là phần nền tảng phục vụ luồng tạo tin đầu tiên; hợp đồng cho toàn bộ API trong kế hoạch chưa hoàn thành.",
        [
            ("Các quyết định đã áp dụng", [
                "Giữ quyết định publish trực tiếp, lương thương lượng, soft delete và bảng saved job. Publish trực tiếp vẫn là công việc tiếp theo, chưa có endpoint publish trong đợt này.",
                "Giữ enum trạng thái DRAFT, ACTIVE, PAUSED, CLOSED, EXPIRED và các mức kinh nghiệm bạn đã chỉnh. REST dùng camelCase; thời gian dùng Instant và UTC."
            ]),
            ("Thay đổi chính", [
                "Tạo contracts/openapi.yaml tại gốc repo cho POST /api/v1/recruiter/jobs. Bản trong docs/openapi.yaml của service là bản sao cùng nội dung tại thời điểm bàn giao.",
                "Hợp đồng mô tả JWT, role và permission, request, response HTTP 201 và các lỗi 400, 401, 403, 404, 409, 503. Draft được phép thiếu nội dung; companyId, status và audit field do server quản lý.",
                "JAVA_HOME ban đầu trỏ JDK 17 gây lỗi release 21. Phiên build đã dùng JDK 21 tại C:/Program Files/Java/jdk-21.0.10; không đổi cấu hình Java toàn máy hoặc phiên bản Spring Boot."
            ]),
            ("Kết quả kiểm tra", [
                "Build bằng JDK 21 thành công. Bộ kiểm thử trên PostgreSQL 17.6 đạt 12 trên 12. Kiểm tra khởi động trên database sạch đạt thêm 1 trên 1; đóng gói executable JAR thành công.",
                "Bằng chứng trong target/test-run.log, target/clean-migration.log và target/package.log. Hai bản OpenAPI có SHA256 giống nhau khi kiểm tra."
            ]),
            ("Phần còn lại", [
                "Mở rộng hợp đồng cho quản lý tin, publish và tìm kiếm; đối chiếu BFF và các contract gRPC, event trước các giai đoạn tích hợp. Chưa nghiệm thu FE hoặc toàn bộ giai đoạn 0 của kế hoạch."
            ]),
        ],
    ),
    (
        "01_database_va_entity.docx",
        "Báo cáo giai đoạn 1",
        "Database migration và entity",
        "Đã hoàn thiện cấu trúc dữ liệu cần cho tạo draft và saved job. Migration chạy được trên schema sạch và schema đã có outbox; Hibernate xác nhận mapping phù hợp PostgreSQL.",
        [
            ("Thay đổi entity", [
                "Thống nhất schema jobs và khai báo bảng cho JobCategory, Skill. JobPost dùng salaryMin và salaryMax kiểu Long, deadline kiểu Instant; bổ sung location, experienceLevel, createdBy và @Version.",
                "Thiết lập trạng thái DRAFT, counter bằng 0, cờ lương thương lượng false; tự ghi createdAt và updatedAt. Bổ sung SavedJob với UUID user, quan hệ tới job và unique user/job.",
                "JobRequirementSkill so sánh theo khóa ghép, không đưa quan hệ lazy vào equals/hashCode. Giữ cascade và orphan removal; thêm helper gắn skill vào job."
            ]),
            ("Migration và cấu hình", [
                "V1 tạo năm bảng nghiệp vụ, khóa ngoại nội bộ, constraint lương và headcount, unique saved job, index theo public query, công ty và người lưu. V2 seed category và skill với ON CONFLICT.",
                "Flyway dùng baseline 0 để tiếp nhận schema có outbox. Không thay đổi bảng outbox. JPA dùng ddl-auto validate; credential lấy từ biến môi trường và hỗ trợ tài khoản migration riêng.",
                "Không tạo foreign key sang database Auth hoặc Company. Tài khoản runtime cần quyền DML; tài khoản migration cần quyền CREATE trên schema jobs. Hướng dẫn ở docs/database-and-running.md."
            ]),
            ("Kết quả kiểm tra", [
                "jobs_test có outbox trước migration: baseline 0, V1 và V2 thành công. jobs_clean có schema jobs trống: V1 và V2 thành công, context khởi động được.",
                "Test đã kiểm tra rollback job và skill, orphan removal, chống trùng saved job và optimistic locking. Database thử nghiệm riêng dùng 127.0.0.1:25432."
            ]),
            ("Giới hạn và công việc tiếp theo", [
                "Soft delete hiện có field và constraint, chưa có API xóa. Chưa đo query plan hoặc SLA tìm kiếm. Database có bảng nghiệp vụ cũ cần đánh giá migration riêng; không tự xóa hoặc tự baseline các bảng đó."
            ]),
        ],
    ),
    (
        "02_xac_thuc_dto_va_loi.docx",
        "Báo cáo giai đoạn 2",
        "Xác thực quyền sở hữu DTO và lỗi",
        "Đã triển khai xác thực và validation cho tạo draft. Recruiter chỉ tạo tin cho công ty được Company Service xác định từ JWT của chính người gọi.",
        [
            ("Xác thực và phân quyền", [
                "JWT được kiểm tra chữ ký, hạn token, UUID subject và roles. Cách suy ra khóa ký tương thích Auth Service hiện tại. Refresh token không có roles bị từ chối.",
                "POST /api/v1/recruiter/jobs yêu cầu role RECRUITER và permission job_post:create hoặc job_post:*. Các route chưa triển khai bị từ chối theo mặc định."
            ]),
            ("Company Client và ownership", [
                "Gọi GET /api/v1/recruiter/company với access token của người gọi; không dùng companyId từ request và không đọc database Company. Timeout kết nối 2 giây, đọc 3 giây, có thể cấu hình.",
                "Company Service trả 404 được ánh xạ thành COMPANY_NOT_FOUND; lỗi truy cập thành 401 hoặc 403; lỗi kết nối, server hoặc response thiếu company ID thành 503. Draft chưa yêu cầu company VERIFIED."
            ]),
            ("DTO và phản hồi lỗi", [
                "JobPostCreationRequest giới hạn title 200 ký tự, nội dung 50000, location 500; salary không âm và min không vượt max; headcount dương; deadline tương lai nếu có; skill không trùng và phải tồn tại.",
                "Draft cho phép thiếu nội dung và category. skillIds mặc định rỗng, salaryCurrency là VND, isSalaryNegotiable là false; ba field này không nhận explicit null. Loại bỏ constructor toàn tham số để Jackson giữ các mặc định.",
                "GlobalExceptionHandler trả error gồm code, message, timestamp và fieldErrors; dữ liệu response dùng DTO, không serialize entity JPA."
            ]),
            ("Kết quả và phần còn lại", [
                "Test HTTP đã xác minh thiếu token, token sai hoặc hết hạn, sai role, thiếu permission, validation sai và Company Service lỗi. Luồng Company dùng HTTP stub, chưa phải kiểm thử với service thật.",
                "Chưa có DTO cập nhật, đổi trạng thái hoặc validation publish. Phân quyền sửa và đọc tin khác công ty sẽ được kiểm tra khi triển khai các endpoint đó."
            ]),
        ],
    ),
    (
        "03_tao_draft_va_kiem_thu.docx",
        "Báo cáo giai đoạn 3",
        "Luồng tạo bản nháp đầu tiên",
        "Đã triển khai và kiểm thử luồng tạo draft từ HTTP đến PostgreSQL. Đây là phần đầu của CRUD và vòng đời tin; chưa hoàn thành toàn bộ giai đoạn 3 hoặc mốc MVP.",
        [
            ("Luồng xử lý đã triển khai", [
                "RecruiterJobController nhận POST /api/v1/recruiter/jobs, kiểm tra request và lấy công ty qua CompanyClient. Việc gọi Company diễn ra trước khi mở transaction database.",
                "JobPostService tạo JobPost ở DRAFT, gán companyId từ Company Service và createdBy từ JWT, kiểm tra category và skills, lưu job cùng liên kết skill trong một transaction.",
                "HTTP 201 trả envelope code, message, data và Location nhận diện draft. Body có thể là {}. GET theo Location chưa được triển khai; không dùng phản hồi này để coi API chi tiết đã sẵn sàng."
            ]),
            ("Kết quả kiểm thử", [
                "Bộ kiểm thử chính đạt 12 trên 12 gồm 11 test tích hợp và 1 test context. Các test bao phủ tạo draft thiếu nội dung, lương thương lượng, skills, quyền truy cập, validation, ownership và lỗi Company.",
                "Đã kiểm tra client không tự gán company hoặc ACTIVE; rollback không để job và skill lệch nhau; orphan removal giữ dữ liệu skill; saved job không trùng; stale update bị chặn.",
                "Kiểm tra migration sạch đạt thêm 1 test context. Lệnh package với skipTests thành công sau bộ test chính; JAR ở target/job-posting-service-0.0.1-SNAPSHOT.jar."
            ]),
            ("Cách kiểm tra lại", [
                "Dùng JDK 21 và database thử nghiệm riêng; thiết lập DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET rồi chạy .\\mvnw.cmd -B test. Test có ghi dữ liệu, không chạy trên database vận hành.",
                "Xem docs/database-and-running.md và OpenAPI tại contracts/openapi.yaml ở gốc repo. Log kiểm thử và đóng gói ở thư mục target."
            ]),
            ("Công việc tiếp theo", [
                "Triển khai danh sách và chi tiết tin của recruiter, cập nhật, soft delete, publish trực tiếp và các chuyển trạng thái. Sau đó mới đến public search, saved job API, gRPC và outbox theo kế hoạch.",
                "Chưa kiểm thử FE, Auth và Company thật, quota, scheduler, Kafka hoặc Docker. Không dùng kết quả hiện tại để đánh dấu toàn service hoàn thành."
            ]),
        ],
    ),
]


def build_report(filename, title, subtitle, introduction, sections, report_date="30 tháng 10 năm 2026"):
    doc = Document()
    section = doc.sections[0]
    section.page_width, section.page_height = Cm(21), Cm(29.7)
    section.top_margin = section.bottom_margin = Cm(1.8)
    section.left_margin = section.right_margin = Cm(2)
    for name in ("Normal", "Title", "Subtitle", "Heading 1"):
        style = doc.styles[name]
        style.font.name = "Calibri"
        style.font.color.rgb = RGBColor(0, 0, 0)
    normal = doc.styles["Normal"]
    normal.font.size = Pt(11)
    normal.paragraph_format.space_after = Pt(5)
    normal.paragraph_format.line_spacing = 1.04
    normal.paragraph_format.widow_control = True
    doc.styles["Title"].font.size = Pt(20)
    doc.styles["Title"].paragraph_format.space_after = Pt(4)
    doc.styles["Subtitle"].font.size = Pt(12)
    doc.styles["Subtitle"].paragraph_format.space_after = Pt(7)
    heading = doc.styles["Heading 1"]
    heading.font.size = Pt(12)
    heading.font.bold = True
    heading.paragraph_format.space_before = Pt(8)
    heading.paragraph_format.space_after = Pt(4)
    heading.paragraph_format.keep_with_next = True
    doc.add_paragraph(title, "Title")
    doc.add_paragraph(subtitle, "Subtitle")
    doc.add_paragraph("Job Posting Service    |    Ngày báo cáo " + report_date)
    doc.add_paragraph(introduction)
    for name, paragraphs in sections:
        doc.add_paragraph(name, "Heading 1")
        for content in paragraphs:
            doc.add_paragraph(content)
    doc.core_properties.title = title + " " + subtitle
    doc.core_properties.subject = "Kết quả triển khai và kiểm thử Job Posting Service"
    doc.core_properties.author = ""
    destination = ROOT / filename
    doc.save(destination)
    with ZipFile(destination) as archive:
        assert archive.testzip() is None
        for name in archive.namelist():
            if name.endswith(".xml"):
                ET.fromstring(archive.read(name))
    loaded = Document(destination)
    assert loaded.paragraphs[0].style.name == "Title"
    assert all(paragraph.text.strip() for paragraph in loaded.paragraphs)
    print(filename, "OK", len(loaded.paragraphs), "paragraphs")


if __name__ == "__main__":
    ROOT.mkdir(parents=True, exist_ok=True)
    for report in REPORTS:
        build_report(*report)
