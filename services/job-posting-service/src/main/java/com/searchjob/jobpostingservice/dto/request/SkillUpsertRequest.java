package com.searchjob.jobpostingservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SkillUpsertRequest(@NotBlank @Size(max = 100) String skillName) {
    public SkillUpsertRequest {
        if (skillName != null) skillName = skillName.strip();
    }
}
