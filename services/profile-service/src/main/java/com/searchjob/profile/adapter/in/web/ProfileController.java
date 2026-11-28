package com.searchjob.profile.adapter.in.web;

import com.searchjob.profile.adapter.in.web.dto.request.CertificateRequest;
import com.searchjob.profile.adapter.in.web.dto.request.EducationRequest;
import com.searchjob.profile.adapter.in.web.dto.request.ExperienceRequest;
import com.searchjob.profile.adapter.in.web.dto.request.ProfileUpdateRequest;
import com.searchjob.profile.adapter.in.web.dto.response.CertificateResponse;
import com.searchjob.profile.adapter.in.web.dto.response.EducationResponse;
import com.searchjob.profile.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.profile.adapter.in.web.dto.response.ExperienceResponse;
import com.searchjob.profile.adapter.in.web.mapper.ProfileWebMapper;
import com.searchjob.profile.application.port.in.CertificateUseCases;
import com.searchjob.profile.application.port.in.EducationUseCases;
import com.searchjob.profile.application.port.in.ExperienceUseCases;
import com.searchjob.profile.application.port.in.ProfileUseCases;
import com.searchjob.profile.security.ProfilePrincipal;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/** Inbound REST adapter exposing candidate profile, skills, education, experience, and certificate endpoints. */
@RestController
@RequestMapping("/api/v1/candidate")
@SecurityRequirement(name = "Bearer Authentication")
@ApiResponse(
        responseCode = "403",
        description = "Yêu cầu quyền ROLE_CANDIDATE",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
public class ProfileController {

    private final ProfileUseCases profileUseCases;
    private final EducationUseCases educationUseCases;
    private final ExperienceUseCases experienceUseCases;
    private final CertificateUseCases certificateUseCases;
    private final ProfileWebMapper webMapper;

    @Autowired
    public ProfileController(
            ProfileUseCases profileUseCases,
            EducationUseCases educationUseCases,
            ExperienceUseCases experienceUseCases,
            CertificateUseCases certificateUseCases,
            ProfileWebMapper webMapper) {
        this.profileUseCases = profileUseCases;
        this.educationUseCases = educationUseCases;
        this.experienceUseCases = experienceUseCases;
        this.certificateUseCases = certificateUseCases;
        this.webMapper = webMapper;
    }

    public ProfileController(
            ProfileUseCases profileUseCases,
            EducationUseCases educationUseCases,
            ExperienceUseCases experienceUseCases,
            CertificateUseCases certificateUseCases) {
        this(profileUseCases, educationUseCases, experienceUseCases, certificateUseCases, new ProfileWebMapper());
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
        var profile = profileUseCases.getOrCreateProfile(webMapper.toCandidateIdentity(principal));
        return webMapper.envelope(webMapper.toResponse(profile));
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
        var updated = profileUseCases.updateProfile(webMapper.toCandidateIdentity(principal), webMapper.toCommand(request));
        return webMapper.envelope(webMapper.toResponse(updated));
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
        var updated = profileUseCases.uploadAvatar(
                webMapper.toCandidateIdentity(principal), webMapper.toFilePayload(file));
        return webMapper.envelope(webMapper.toResponse(updated));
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
        var updated = profileUseCases.deleteAvatar(webMapper.toCandidateIdentity(principal));
        return webMapper.envelope(webMapper.toResponse(updated));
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
        List<String> skills = profileUseCases.getSkills(webMapper.toCandidateIdentity(principal));
        return webMapper.envelope(Map.of("skills", skills));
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
        var updated = profileUseCases.setSkills(webMapper.toCandidateIdentity(principal), request.skills());
        return webMapper.envelope(Map.of("skills", updated.getSkills()));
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
        return webMapper.envelope(Map.of("items",
                webMapper.toEducationResponses(educationUseCases.getEducation(principal.userId()))));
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
        EducationResponse response = webMapper.toResponse(
                educationUseCases.addEducation(principal.userId(), webMapper.toCommand(request)));
        return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.envelope(response));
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
        var updated = educationUseCases.updateEducation(principal.userId(), id, webMapper.toCommand(request));
        return webMapper.envelope(webMapper.toResponse(updated));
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
        educationUseCases.deleteEducation(principal.userId(), id);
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
        return webMapper.envelope(Map.of("items",
                webMapper.toExperienceResponses(experienceUseCases.getExperience(principal.userId()))));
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
        ExperienceResponse response = webMapper.toResponse(
                experienceUseCases.addExperience(principal.userId(), webMapper.toCommand(request)));
        return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.envelope(response));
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
        var updated = experienceUseCases.updateExperience(principal.userId(), id, webMapper.toCommand(request));
        return webMapper.envelope(webMapper.toResponse(updated));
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
        experienceUseCases.deleteExperience(principal.userId(), id);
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
        return webMapper.envelope(Map.of("items",
                webMapper.toCertificateResponses(certificateUseCases.getCertificates(principal.userId()))));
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
        CertificateResponse response = webMapper.toResponse(
                certificateUseCases.addCertificate(principal.userId(), webMapper.toCommand(request)));
        return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.envelope(response));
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
        var updated = certificateUseCases.uploadCertificateAttachment(
                principal.userId(), id, webMapper.toFilePayload(file));
        return webMapper.envelope(webMapper.toResponse(updated));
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
        certificateUseCases.deleteCertificateAttachment(principal.userId(), id);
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
        certificateUseCases.deleteCertificate(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @Schema(description = "Dữ liệu yêu cầu cập nhật danh sách kỹ năng")
    public record SkillsRequest(
            @Schema(description = "Danh sách kỹ năng chuyên môn", example = "[\"Java\", \"Spring Boot\", \"PostgreSQL\", \"Docker\", \"Microservices\"]")
            @NotEmpty List<@NotBlank @Size(max = 100) String> skills
    ) {}
}
