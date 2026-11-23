package com.searchjob.profile.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

@Schema(description = "Dữ liệu yêu cầu cập nhật hồ sơ cá nhân của ứng viên")
public record ProfileUpdateRequest(
        @Schema(description = "Họ và tên đầy đủ của ứng viên", example = "Nguyễn Văn A")
        @Size(max = 150) String fullName,

        @Schema(description = "Địa chỉ email liên hệ", example = "candidate@example.com")
        @Email @Size(max = 320) String email,

        @Schema(description = "Số điện thoại liên lạc", example = "+84901234567")
        @Size(max = 30) String phone,

        @Schema(description = "Tiêu đề nghề nghiệp / vị trí hiện tại", example = "Senior Java Backend Engineer")
        @Size(max = 200) String headline,

        @Schema(description = "Tóm tắt bản thân, thế mạnh và định hướng sự nghiệp", example = "Kỹ sư phần mềm 5 năm kinh nghiệm về Spring Boot, Microservices và Distributed Systems.")
        @Size(max = 5000) String summary,

        @Schema(description = "Tỉnh/Thành phố sinh sống", example = "Hà Nội, Việt Nam")
        @Size(max = 200) String location,

        @Schema(description = "Đường dẫn ảnh đại diện (URL)", example = "https://cdn.example.com/avatars/user-1.jpg")
        @Size(max = 1000) String avatarUrl,

        @Schema(description = "Ngày tháng năm sinh (ISO-8601 UTC)", example = "1998-05-15T00:00:00Z")
        Instant dob,

        @Schema(description = "Giới tính (MALE, FEMALE, OTHER)", example = "MALE")
        @Size(max = 10) String gender,

        @Schema(description = "Địa chỉ chi tiết nơi ở", example = "Số 123 Đường Cầu Giấy, Phường Dịch Vọng, Quận Cầu Giấy")
        @Size(max = 500) String address,

        @Schema(description = "Vị trí công việc mong muốn ứng tuyển", example = "Backend Tech Lead")
        @Size(max = 150) String desiredJobTitle,

        @Schema(description = "Mức lương tối thiểu kỳ vọng (VNĐ)", example = "25000000")
        Long minDesiredSalary,

        @Schema(description = "Mức lương tối đa kỳ vọng (VNĐ)", example = "45000000")
        Long maxDesiredSalary,

        @Schema(description = "Đơn vị tiền tệ (mặc định VND)", example = "VND")
        @Size(max = 10) String currency,

        @Schema(description = "Địa điểm mong muốn làm việc", example = "Hà Nội (Hybrid)")
        @Size(max = 200) String desiredLocation,

        @Schema(description = "Tổng số năm kinh nghiệm làm việc", example = "5")
        Integer yearsOfExperience,

        @Schema(description = "Trạng thái tìm việc (ACTIVELY_LOOKING, OPEN_TO_OFFERS, NOT_LOOKING)", example = "ACTIVELY_LOOKING")
        @Size(max = 30) String jobSearchStatus,

        @Schema(description = "Cho phép nhà tuyển dụng tìm thấy hồ sơ của bạn (tương đương is_public)", example = "true")
        Boolean searchable,

        @Schema(description = "Hiển thị công khai địa chỉ email với nhà tuyển dụng", example = "true")
        Boolean showEmail,

        @Schema(description = "Hiển thị công khai số điện thoại với nhà tuyển dụng", example = "false")
        Boolean showPhone,

        @Schema(description = "Ngành nghề ứng viên muốn làm, tối đa 3 lựa chọn", example = "[\"IT Phần mềm\", \"Ngân hàng\"]")
        @Size(max = 3) List<@NotBlank @Size(max = 100) String> desiredIndustries,

        @Schema(description = "Nhóm số năm kinh nghiệm theo lựa chọn của giao diện", example = "UNDER_1_YEAR")
        @Size(max = 50) String experienceLevel,

        @Schema(description = "Cho phép thương lượng mức lương", example = "true")
        Boolean salaryNegotiable,

        @Schema(description = "Danh sách địa điểm làm việc mong muốn, tối đa 5 lựa chọn", example = "[\"Đà Nẵng\", \"Hà Nội\"]")
        @Size(max = 5) List<@NotBlank @Size(max = 200) String> desiredLocations,

        @Schema(description = "Các cấp bậc hiện tại/mong muốn, tối đa 5 lựa chọn", example = "[\"Mới tốt nghiệp\"]")
        @Size(max = 5) List<@NotBlank @Size(max = 100) String> currentSeniorityLevels,

        @Schema(description = "Hình thức làm việc mong muốn, tối đa 5 lựa chọn", example = "[\"Freelance\", \"Full-time\"]")
        @Size(max = 5) List<@NotBlank @Size(max = 100) String> employmentTypes,

        @Schema(description = "Chế độ làm việc mong muốn theo job-service", allowableValues = {"ONSITE", "HYBRID", "REMOTE"}, example = "HYBRID")
        @Pattern(regexp = "^$|ONSITE|HYBRID|REMOTE", message = "workMode must be one of ONSITE, HYBRID, REMOTE")
        @Size(max = 20) String workMode,

        @Schema(description = "Tùy chọn chế độ/phúc lợi mong muốn")
        @Valid WorkPreferencesRequest workPreferences
) {
    /** Constructor compatible with the previous complete profile request. */
    public ProfileUpdateRequest(String fullName, String email, String phone, String headline, String summary,
                                String location, String avatarUrl, Instant dob, String gender, String address,
                                String desiredJobTitle, Long minDesiredSalary, Long maxDesiredSalary, String currency,
                                String desiredLocation, Integer yearsOfExperience, String jobSearchStatus,
                                Boolean searchable, Boolean showEmail, Boolean showPhone) {
        this(fullName, email, phone, headline, summary, location, avatarUrl, dob, gender, address,
                desiredJobTitle, minDesiredSalary, maxDesiredSalary, currency, desiredLocation, yearsOfExperience,
                jobSearchStatus, searchable, showEmail, showPhone, null, null, null, null, null, null, null, null);
    }

    /**
     * Constructor tương thích ngược cho các unit tests và code cũ.
     */
    public ProfileUpdateRequest(String fullName, String email, String phone, String headline, String summary,
                                String location, String avatarUrl, Boolean searchable, Boolean showEmail, Boolean showPhone) {
        this(fullName, email, phone, headline, summary, location, avatarUrl, null, null, null, null, null, null, "VND", null, null, null, searchable, showEmail, showPhone);
    }

    /**
     * Constructor tương thích ngược cho các unit tests và code cũ có tiêu chí tìm việc nhưng chưa có workMode.
     */
    public ProfileUpdateRequest(String fullName, String email, String phone, String headline, String summary,
                                String location, String avatarUrl, Instant dob, String gender, String address,
                                String desiredJobTitle, Long minDesiredSalary, Long maxDesiredSalary, String currency,
                                String desiredLocation, Integer yearsOfExperience, String jobSearchStatus,
                                Boolean searchable, Boolean showEmail, Boolean showPhone,
                                List<String> desiredIndustries, String experienceLevel, Boolean salaryNegotiable,
                                List<String> desiredLocations, List<String> currentSeniorityLevels,
                                List<String> employmentTypes, WorkPreferencesRequest workPreferences) {
        this(fullName, email, phone, headline, summary, location, avatarUrl, dob, gender, address,
                desiredJobTitle, minDesiredSalary, maxDesiredSalary, currency, desiredLocation, yearsOfExperience,
                jobSearchStatus, searchable, showEmail, showPhone, desiredIndustries, experienceLevel,
                salaryNegotiable, desiredLocations, currentSeniorityLevels, employmentTypes, null, workPreferences);
    }

    @Schema(description = "Các chế độ/phúc lợi mong muốn")
    public record WorkPreferencesRequest(
            @Schema(description = "Mong muốn làm việc Hybrid", example = "true") Boolean hybrid,
            @Schema(description = "Mong muốn có thưởng tháng 13 trở lên", example = "true") Boolean thirteenthMonthSalary,
            @Schema(description = "Mong muốn có bảo hiểm sức khỏe", example = "true") Boolean healthInsurance
    ) {}
}
