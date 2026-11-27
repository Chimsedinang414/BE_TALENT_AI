package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Yêu cầu tạo mới hoặc cập nhật kỹ năng chuyên môn")
public record SkillUpsertRequest(
        @Schema(description = "Tên kỹ năng (tối đa 100 ký tự)", example = "Spring Boot")
        @NotBlank @Size(max = 100) String skillName
) {
    public SkillUpsertRequest {
        if (skillName != null) skillName = skillName.strip();
    }

    public com.searchjob.jobpostingservice.application.command.SkillUpsertRequest toApplication() {
        return new com.searchjob.jobpostingservice.application.command.SkillUpsertRequest(skillName());
    }
}
