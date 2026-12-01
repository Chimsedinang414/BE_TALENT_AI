package com.searchjob.profile.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.searchjob.profile.domain.model.Education;

import java.time.Instant;

/** Web response DTO matching the JSON serialization contract of education items. */
public record EducationResponse(
        String id,
        String userId,
        String school,
        String degree,
        String fieldOfStudy,
        String description,
        Instant startDate,
        Instant endDate,
        @JsonProperty("isStudying") boolean isStudying
) {
    public static EducationResponse from(Education education) {
        return new EducationResponse(
                education.getId(),
                education.getUserId(),
                education.getSchool(),
                education.getDegree(),
                education.getFieldOfStudy(),
                education.getDescription(),
                education.getStartDate(),
                education.getEndDate(),
                education.isStudying()
        );
    }
}
