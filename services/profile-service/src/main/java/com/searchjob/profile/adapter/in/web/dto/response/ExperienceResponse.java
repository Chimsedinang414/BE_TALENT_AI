package com.searchjob.profile.adapter.in.web.dto.response;

import com.searchjob.profile.domain.model.Experience;

import java.time.Instant;

/** Web response DTO matching the JSON serialization contract of work experience items. */
public record ExperienceResponse(
        String id,
        String userId,
        String company,
        String title,
        String location,
        String description,
        Instant startDate,
        Instant endDate,
        boolean current
) {
    public static ExperienceResponse from(Experience experience) {
        return new ExperienceResponse(
                experience.getId(),
                experience.getUserId(),
                experience.getCompany(),
                experience.getTitle(),
                experience.getLocation(),
                experience.getDescription(),
                experience.getStartDate(),
                experience.getEndDate(),
                experience.isCurrent()
        );
    }
}
