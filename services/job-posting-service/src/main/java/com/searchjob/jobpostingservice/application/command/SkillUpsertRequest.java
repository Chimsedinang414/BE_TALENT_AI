package com.searchjob.jobpostingservice.application.command;

public record SkillUpsertRequest(
        String skillName
) {
    public SkillUpsertRequest {
        if (skillName != null) skillName = skillName.strip();
    }
}
