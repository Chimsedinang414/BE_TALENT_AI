package com.searchjob.profile.adapter.in.web;

import com.searchjob.profile.adapter.in.web.dto.request.UpdateCvRequest;
import com.searchjob.profile.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.profile.adapter.in.web.mapper.ProfileWebMapper;
import com.searchjob.profile.application.port.in.ResumeUseCases;
import com.searchjob.profile.security.ProfilePrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** Inbound REST adapter for managing candidate resumes (CVs) and version history. */
@RestController
@RequestMapping("/api/v1/cvs")
@Tag(name = "Candidate Resumes (CVs)", description = "Quản lý tải lên CV, xem chi tiết, phân chia phiên bản và thiết lập CV mặc định")
@SecurityRequirement(name = "Bearer Authentication")
@ApiResponse(
        responseCode = "403",
        description = "Yêu cầu quyền ROLE_CANDIDATE",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
public class ResumeController {

    private final ResumeUseCases resumeUseCases;
    private final ProfileWebMapper webMapper;

    @Autowired
    public ResumeController(ResumeUseCases resumeUseCases, ProfileWebMapper webMapper) {
        this.resumeUseCases = resumeUseCases;
        this.webMapper = webMapper;
    }

    public ResumeController(ResumeUseCases resumeUseCases) {
        this(resumeUseCases, new ProfileWebMapper());
    }

    @Operation(
            summary = "Lấy danh sách CV của ứng viên",
            description = "Trả về toàn bộ danh sách các CV mà ứng viên đã tải lên, sắp xếp theo thời gian mới nhất."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách CV thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public Map<String, Object> list(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return webMapper.envelope(Map.of("items",
                webMapper.toResumeResponses(resumeUseCases.listResumes(principal.userId()))));
    }

    @Operation(
            summary = "Tải lên CV mới",
            description = "Tải lên file CV định dạng PDF hoặc DOCX (tối đa 5 MB). File được lưu trên Cloudinary và tạo bản ghi metadata CV version 1. Nếu chưa có CV nào, hệ thống sẽ tự động đặt CV này làm mặc định."
    )
    @ApiResponse(responseCode = "201", description = "Tải lên CV thành công")
    @ApiResponse(responseCode = "400", description = "File không đúng định dạng (chỉ chấp nhận PDF/DOCX) hoặc vượt quá 5MB", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> upload(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "File CV tải lên (PDF hoặc DOCX, dung lượng tối đa 5 MB)", required = true)
            @RequestPart("file") MultipartFile file) {
        var uploaded = resumeUseCases.uploadResume(principal.userId(), webMapper.toFilePayload(file), null);
        return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.envelope(webMapper.toResponse(uploaded)));
    }

    @Operation(
            summary = "Lấy chi tiết một CV (Dành cho Ứng viên hoặc Nhà tuyển dụng)",
            description = "Trả về thông tin chi tiết của một CV theo ID. Yêu cầu đăng nhập. Nếu là Ứng viên (ROLE_CANDIDATE) thì chỉ xem được CV của chính mình. Nếu là Nhà tuyển dụng (ROLE_RECRUITER) hoặc Quản trị viên (ROLE_ADMIN) thì có thể xem CV của ứng viên."
    )
    @ApiResponse(responseCode = "200", description = "Lấy chi tiết CV thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Không có quyền truy cập CV này", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public Map<String, Object> get(
            @Parameter(hidden = true) Authentication authentication,
            @Parameter(description = "Mã định danh (ID) của CV", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập để xem CV");
        }
        boolean isRecruiterOrAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER") || a.getAuthority().equals("ROLE_ADMIN"));
        if (isRecruiterOrAdmin) {
            return webMapper.envelope(webMapper.toResponse(resumeUseCases.getResumeForRecruiter(id)));
        }
        if (authentication.getPrincipal() instanceof ProfilePrincipal principal) {
            return webMapper.envelope(webMapper.toResponse(
                    resumeUseCases.getCandidateResume(principal.userId(), id)));
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền truy cập tài nguyên này");
    }

    @Operation(
            summary = "Chỉnh sửa thông tin CV (tiêu đề, trạng thái mặc định)",
            description = "Cập nhật tiêu đề hiển thị (cvTitle) hoặc thay đổi trạng thái mặc định của CV."
    )
    @ApiResponse(responseCode = "200", description = "Cập nhật thông tin CV thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public Map<String, Object> update(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của CV", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id,
            @Valid @RequestBody UpdateCvRequest request) {
        var updated = resumeUseCases.updateResumeMetadata(principal.userId(), id, webMapper.toCommand(request));
        return webMapper.envelope(webMapper.toResponse(updated));
    }

    @Operation(
            summary = "Cập nhật / thay thế file CV mới",
            description = "Tải lên file CV mới (PDF hoặc DOCX <= 5MB) để thay thế nội dung file của CV hiện tại trên Cloudinary, đồng thời có thể cập nhật lại tiêu đề."
    )
    @ApiResponse(responseCode = "200", description = "Thay thế file CV thành công")
    @ApiResponse(responseCode = "400", description = "File không đúng định dạng hoặc vượt quá 5MB", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping(path = "/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> updateFile(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của CV", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id,
            @Parameter(description = "File CV mới thay thế (PDF hoặc DOCX, dung lượng tối đa 5 MB)", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "Tiêu đề mới của CV (tùy chọn)")
            @RequestParam(value = "title", required = false) String title) {
        var updated = resumeUseCases.replaceResumeFile(principal.userId(), id, webMapper.toFilePayload(file), title);
        return webMapper.envelope(webMapper.toResponse(updated));
    }

    @Operation(
            summary = "Xóa CV",
            description = "Xóa file CV khỏi Cloudinary và xóa bản ghi metadata trong cơ sở dữ liệu. Nếu CV bị xóa đang là mặc định, hệ thống sẽ tự động gán mặc định cho CV còn lại gần nhất."
    )
    @ApiResponse(responseCode = "204", description = "Xóa CV thành công (không có nội dung phản hồi)")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của CV cần xóa", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id) {
        resumeUseCases.deleteResume(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @Operation(
            summary = "Lấy các phiên bản của một CV",
            description = "Trả về danh sách tất cả các phiên bản (v1, v2, v3...) thuộc cùng một CV gốc (cvId hoặc ID của một CV bất kỳ trong chuỗi phiên bản)."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách phiên bản thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}/versions")
    public Map<String, Object> versions(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh gốc (cvId) hoặc ID của CV", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id) {
        return webMapper.envelope(Map.of("items",
                webMapper.toResumeResponses(resumeUseCases.listResumeVersions(principal.userId(), id))));
    }

    @Operation(
            summary = "Tải lên phiên bản mới của CV",
            description = "Tải lên một file CV mới (PDF hoặc DOCX <= 5MB) liên kết với CV gốc hiện tại. Số phiên bản sẽ tự động tăng dần (v1 -> v2, v3...)."
    )
    @ApiResponse(responseCode = "201", description = "Tải lên phiên bản mới thành công")
    @ApiResponse(responseCode = "400", description = "File không đúng định dạng hoặc vượt quá dung lượng", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV gốc", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(path = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> addVersion(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh gốc (cvId) hoặc ID của CV", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id,
            @Parameter(description = "File CV phiên bản mới (PDF hoặc DOCX, dung lượng tối đa 5 MB)", required = true)
            @RequestPart("file") MultipartFile file) {
        var uploaded = resumeUseCases.uploadResume(principal.userId(), webMapper.toFilePayload(file), id);
        return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.envelope(webMapper.toResponse(uploaded)));
    }

    @Operation(
            summary = "Đặt làm CV mặc định",
            description = "Thiết lập CV chỉ định làm CV mặc định khi ứng viên nộp hồ sơ ứng tuyển việc làm. Tất cả các CV khác của ứng viên sẽ được chuyển về không mặc định."
    )
    @ApiResponse(responseCode = "204", description = "Đặt CV mặc định thành công (không có nội dung phản hồi)")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy CV", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PatchMapping("/{id}/default")
    public ResponseEntity<Void> setDefault(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của CV", example = "d4e5f6a7-b8c9-0d1e-2f3a-4b5c6d7e8f9a")
            @PathVariable String id) {
        resumeUseCases.setDefaultResume(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }
}
