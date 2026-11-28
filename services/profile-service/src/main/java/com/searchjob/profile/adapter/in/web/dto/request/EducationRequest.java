package com.searchjob.profile.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Schema(description = "Dữ liệu yêu cầu thêm hoặc cập nhật thông tin học vấn của ứng viên")
public record EducationRequest(
        @Schema(description = "Tên trường đại học / cao đẳng / viện đào tạo", example = "Đại học Bách Khoa Hà Nội", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200) String school,

        @Schema(description = "Bằng cấp / trình độ học vấn", example = "Kỹ sư Công nghệ Thông tin")
        @Size(max = 150) String degree,

        @Schema(description = "Chuyên ngành đào tạo", example = "Khoa học Máy tính")
        @Size(max = 150) String fieldOfStudy,

        @Schema(description = "Mô tả chi tiết về thành tích, đề tài hoặc hoạt động tại trường", example = "Tốt nghiệp loại Giỏi, GPA 3.6/4.0")
        @Size(max = 2000) String description,

        @Schema(description = "Thời gian bắt đầu học (ISO-8601 UTC)", example = "2018-09-01T00:00:00Z")
        Instant startDate,

        @Schema(description = "Thời gian tốt nghiệp hoặc dự kiến tốt nghiệp (ISO-8601 UTC)", example = "2023-06-30T00:00:00Z")
        Instant endDate,

        @Schema(description = "Đang theo học tại trường (chưa tốt nghiệp)", example = "false")
        boolean isStudying
) {
    /** Constructor compatible with requests omitting isStudying. */
    public EducationRequest(String school, String degree, String fieldOfStudy,
                            String description, Instant startDate, Instant endDate) {
        this(school, degree, fieldOfStudy, description, startDate, endDate, false);
    }
}
