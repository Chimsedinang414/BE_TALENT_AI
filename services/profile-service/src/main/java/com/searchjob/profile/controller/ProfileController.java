package com.searchjob.profile.controller;

import com.searchjob.profile.dto.*;
import com.searchjob.profile.entity.Certificate;
import com.searchjob.profile.entity.Education;
import com.searchjob.profile.entity.Experience;
import com.searchjob.profile.entity.Profile;
import com.searchjob.profile.exception.ErrorResponse;
import com.searchjob.profile.security.ProfilePrincipal;
import com.searchjob.profile.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/candidate")
@SecurityRequirement(name = "Bearer Authentication")
@io.swagger.v3.oas.annotations.responses.ApiResponse(
        responseCode = "403",
        description = "Yêu cầu quyền ROLE_CANDIDATE",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
public class ProfileController {

    private final ProfileService service;

    public ProfileController(ProfileService service) {
        this.service = service;
    }

    // ==========================================
    // 1. Candidate Profile
    // ==========================================

    @Tag(name = "Candidate Profile")
    @Operation(
            summary = "Lấy thông tin hồ sơ ứng viên",
            description = "Trả về thông tin hồ sơ của ứng viên hiện tại. Nếu hồ sơ chưa tồn tại trong cơ sở dữ liệu MongoDB, hệ thống sẽ tự động khởi tạo bản ghi mới dựa trên claims (email, displayName) có trong JWT token."
    )
    @ApiResponse(responseCode = "200", description = "Lấy hồ sơ thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/profile")
    public Map<String, Object> getProfile(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return data(service.getOrCreate(principal.userId(), principal.claims()));
    }

    @Tag(name = "Candidate Profile")
    @Operation(
            summary = "Cập nhật hồ sơ ứng viên",
            description = "Cập nhật các thông tin cá nhân: họ tên, email, số điện thoại, tiêu đề, tóm tắt, địa điểm, avatar URL và các tùy chọn quyền riêng tư."
    )
    @ApiResponse(responseCode = "200", description = "Cập nhật hồ sơ thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu đầu vào không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/profile")
    public Map<String, Object> updateProfile(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Valid @RequestBody ProfileUpdateRequest request) {
        return data(service.updateProfile(principal.userId(), principal.claims(), request));
    }

    @Tag(name = "Candidate Profile")
    @Operation(
            summary = "Tải lên ảnh đại diện ứng viên (Cloudinary)",
            description = "Tải lên file ảnh (JPEG, PNG, WEBP, GIF tối đa 5MB) lưu trữ trực tiếp trên Cloudinary với định dạng và chất lượng tự động tối ưu hóa."
    )
    @ApiResponse(responseCode = "200", description = "Tải lên ảnh đại diện thành công")
    @ApiResponse(responseCode = "400", description = "File không hợp lệ hoặc quá kích thước quy định", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(path = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadAvatar(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "File ảnh đại diện (JPG, PNG, WEBP, GIF - tối đa 5MB)", required = true)
            @RequestPart("file") MultipartFile file) {
        return data(service.uploadAvatar(principal.userId(), principal.claims(), file));
    }

    @Tag(name = "Candidate Profile")
    @Operation(
            summary = "Xóa ảnh đại diện ứng viên",
            description = "Xóa ảnh đại diện hiện tại khỏi Cloudinary và làm rỗng trường avatarUrl trong hồ sơ."
    )
    @ApiResponse(responseCode = "200", description = "Xóa ảnh đại diện thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/avatar")
    public Map<String, Object> deleteAvatar(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return data(service.deleteAvatar(principal.userId(), principal.claims()));
    }

    // ==========================================
    // 2. Candidate Skills
    // ==========================================

    @Tag(name = "Candidate Skills")
    @Operation(
            summary = "Lấy danh sách kỹ năng chuyên môn",
            description = "Trả về mảng danh sách các kỹ năng của ứng viên hiện tại."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách kỹ năng thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/skills")
    public Map<String, Object> getSkills(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("skills", service.getOrCreate(principal.userId(), principal.claims()).skills));
    }

    @Tag(name = "Candidate Skills")
    @Operation(
            summary = "Cập nhật danh sách kỹ năng",
            description = "Thay thế toàn bộ danh sách kỹ năng hiện tại bằng danh sách mới. Hệ thống sẽ tự động chuẩn hóa: cắt khoảng trắng, loại bỏ chuỗi rỗng và lọc trùng lặp."
    )
    @ApiResponse(responseCode = "200", description = "Cập nhật danh sách kỹ năng thành công")
    @ApiResponse(responseCode = "400", description = "Danh sách kỹ năng rỗng hoặc có phần tử không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/skills")
    public Map<String, Object> setSkills(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Valid @RequestBody SkillsRequest request) {
        return data(Map.of("skills", service.setSkills(principal.userId(), principal.claims(), request.skills()).skills));
    }

    // ==========================================
    // 3. Candidate Education
    // ==========================================

    @Tag(name = "Candidate Education")
    @Operation(
            summary = "Lấy danh sách học vấn",
            description = "Trả về danh sách tất cả các mục học vấn của ứng viên, được sắp xếp theo thời gian bắt đầu giảm dần (mới nhất trước)."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách học vấn thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/education")
    public Map<String, Object> getEducation(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.getEducation(principal.userId())));
    }

    @Tag(name = "Candidate Education")
    @Operation(
            summary = "Thêm thông tin học vấn mới",
            description = "Tạo một mục học vấn mới (trường học, bằng cấp, chuyên ngành, mô tả, ngày bắt đầu và kết thúc)."
    )
    @ApiResponse(responseCode = "201", description = "Thêm học vấn thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu trường học hoặc thời gian không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/education")
    public ResponseEntity<Map<String, Object>> addEducation(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Valid @RequestBody EducationRequest request) {
        Education education = service.addEducation(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(data(education));
    }

    @Tag(name = "Candidate Education")
    @Operation(
            summary = "Cập nhật thông tin học vấn",
            description = "Cập nhật chi tiết một mục học vấn thuộc quyền sở hữu của ứng viên theo ID."
    )
    @ApiResponse(responseCode = "200", description = "Cập nhật học vấn thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu cập nhật không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy mục học vấn hoặc không thuộc quyền sở hữu", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/education/{id}")
    public Map<String, Object> updateEducation(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của mục học vấn", example = "a1b2c3d4-e5f6-7a8b-9c0d-1e2f3a4b5c6d")
            @PathVariable String id,
            @Valid @RequestBody EducationRequest request) {
        return data(service.updateEducation(principal.userId(), id, request));
    }

    @Tag(name = "Candidate Education")
    @Operation(
            summary = "Xóa thông tin học vấn",
            description = "Xóa vĩnh viễn một mục học vấn thuộc quyền sở hữu của ứng viên theo ID."
    )
    @ApiResponse(responseCode = "204", description = "Xóa học vấn thành công (không có nội dung phản hồi)")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy mục học vấn", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/education/{id}")
    public ResponseEntity<Void> deleteEducation(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của mục học vấn", example = "a1b2c3d4-e5f6-7a8b-9c0d-1e2f3a4b5c6d")
            @PathVariable String id) {
        service.deleteEducation(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // 4. Candidate Experience
    // ==========================================

    @Tag(name = "Candidate Experience")
    @Operation(
            summary = "Lấy danh sách kinh nghiệm làm việc",
            description = "Trả về toàn bộ danh sách kinh nghiệm làm việc của ứng viên hiện tại, sắp xếp theo thời gian mới nhất."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách kinh nghiệm thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/experience")
    public Map<String, Object> getExperience(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.getExperience(principal.userId())));
    }

    @Tag(name = "Candidate Experience")
    @Operation(
            summary = "Thêm kinh nghiệm làm việc mới",
            description = "Thêm một vị trí công việc mới (công ty, chức danh, địa điểm, mô tả, ngày bắt đầu, ngày kết thúc, cờ đang làm việc)."
    )
    @ApiResponse(responseCode = "201", description = "Thêm kinh nghiệm thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu công ty hoặc chức danh thiếu", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/experience")
    public ResponseEntity<Map<String, Object>> addExperience(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Valid @RequestBody ExperienceRequest request) {
        Experience experience = service.addExperience(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(data(experience));
    }

    @Tag(name = "Candidate Experience")
    @Operation(
            summary = "Cập nhật kinh nghiệm làm việc",
            description = "Cập nhật chi tiết một mục kinh nghiệm làm việc theo ID."
    )
    @ApiResponse(responseCode = "200", description = "Cập nhật kinh nghiệm thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy mục kinh nghiệm", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/experience/{id}")
    public Map<String, Object> updateExperience(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của mục kinh nghiệm", example = "b2c3d4e5-f6a7-8b9c-0d1e-2f3a4b5c6d7e")
            @PathVariable String id,
            @Valid @RequestBody ExperienceRequest request) {
        return data(service.updateExperience(principal.userId(), id, request));
    }

    @Tag(name = "Candidate Experience")
    @Operation(
            summary = "Xóa kinh nghiệm làm việc",
            description = "Xóa một mục kinh nghiệm làm việc theo ID."
    )
    @ApiResponse(responseCode = "204", description = "Xóa kinh nghiệm thành công (không có nội dung phản hồi)")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy mục kinh nghiệm", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/experience/{id}")
    public ResponseEntity<Void> deleteExperience(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của mục kinh nghiệm", example = "b2c3d4e5-f6a7-8b9c-0d1e-2f3a4b5c6d7e")
            @PathVariable String id) {
        service.deleteExperience(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // 5. Candidate Certificates
    // ==========================================

    @Tag(name = "Candidate Certificates")
    @Operation(
            summary = "Lấy danh sách chứng chỉ nghề nghiệp",
            description = "Trả về danh sách chứng chỉ của ứng viên hiện tại, sắp xếp theo ngày cấp mới nhất."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách chứng chỉ thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/certificates")
    public Map<String, Object> getCertificates(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.getCertificates(principal.userId())));
    }

    @Tag(name = "Candidate Certificates")
    @Operation(
            summary = "Thêm chứng chỉ nghề nghiệp mới",
            description = "Tạo một bản ghi chứng chỉ mới (tên, tổ chức cấp, mã xác thực, URL chứng chỉ, ngày cấp, ngày hết hạn)."
    )
    @ApiResponse(responseCode = "201", description = "Thêm chứng chỉ thành công")
    @ApiResponse(responseCode = "400", description = "Tên chứng chỉ bị trống hoặc dữ liệu sai định dạng", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/certificates")
    public ResponseEntity<Map<String, Object>> addCertificate(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Valid @RequestBody CertificateRequest request) {
        Certificate certificate = service.addCertificate(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(data(certificate));
    }

    @Tag(name = "Candidate Certificates")
    @Operation(summary = "Tải lên tệp chứng chỉ", description = "Tải ảnh hoặc PDF chứng chỉ lên Cloudinary và gắn vào chứng chỉ hiện có. Hỗ trợ PDF, JPEG, PNG, WEBP, GIF tối đa 5 MB.")
    @ApiResponse(responseCode = "200", description = "Tải tệp chứng chỉ thành công")
    @ApiResponse(responseCode = "400", description = "Tệp không hợp lệ hoặc vượt quá 5 MB", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy chứng chỉ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(path = "/certificates/{id}/attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadCertificateAttachment(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,
            @RequestPart("file") MultipartFile file) {
        return data(service.uploadCertificateAttachment(principal.userId(), id, file));
    }

    @Tag(name = "Candidate Certificates")
    @Operation(summary = "Xóa tệp chứng chỉ", description = "Gỡ tệp đính kèm khỏi chứng chỉ và xóa asset trên Cloudinary.")
    @ApiResponse(responseCode = "204", description = "Tệp chứng chỉ đã bị xóa")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy chứng chỉ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/certificates/{id}/attachment")
    public ResponseEntity<Void> deleteCertificateAttachment(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id) {
        service.deleteCertificateAttachment(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @Tag(name = "Candidate Certificates")
    @Operation(
            summary = "Xóa chứng chỉ nghề nghiệp",
            description = "Xóa một bản ghi chứng chỉ thuộc sở hữu của ứng viên theo ID."
    )
    @ApiResponse(responseCode = "204", description = "Xóa chứng chỉ thành công (không có nội dung phản hồi)")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Không tìm thấy chứng chỉ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/certificates/{id}")
    public ResponseEntity<Void> deleteCertificate(
            @Parameter(hidden = true) @AuthenticationPrincipal ProfilePrincipal principal,
            @Parameter(description = "Mã định danh (ID) của chứng chỉ", example = "c3d4e5f6-a7b8-9c0d-1e2f-3a4b5c6d7e8f")
            @PathVariable String id) {
        service.deleteCertificate(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    // Helper wrap chuẩn { success: true, data: ... }
    private Map<String, Object> data(Object value) {
        return Map.of("success", true, "data", value);
    }

    @Schema(description = "Dữ liệu yêu cầu cập nhật danh sách kỹ năng")
    public record SkillsRequest(
            @Schema(description = "Danh sách kỹ năng chuyên môn", example = "[\"Java\", \"Spring Boot\", \"PostgreSQL\", \"Docker\", \"Microservices\"]")
            @NotEmpty List<@NotBlank @Size(max = 100) String> skills
    ) {}
}
