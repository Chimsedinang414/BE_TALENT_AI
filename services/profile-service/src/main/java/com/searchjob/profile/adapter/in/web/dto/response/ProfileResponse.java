package com.searchjob.profile.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.searchjob.profile.domain.model.Profile;

import java.time.Instant;
import java.util.List;

/** Web response DTO matching the JSON serialization contract of the candidate profile resource. */
public record ProfileResponse(
        String id,
        String userId,
        String fullName,
        String email,
        String phone,
        String headline,
        String summary,
        String location,
        String avatarUrl,
        String avatarPublicId,
        Instant dob,
        String gender,
        String address,
        String desiredJobTitle,
        Long minDesiredSalary,
        Long maxDesiredSalary,
        String currency,
        String desiredLocation,
        List<String> desiredLocations,
        Integer yearsOfExperience,
        String experienceLevel,
        List<String> desiredIndustries,
        boolean salaryNegotiable,
        List<String> currentSeniorityLevels,
        List<String> employmentTypes,
        String workMode,
        WorkPreferencesResponse workPreferences,
        String jobSearchStatus,
        PrivacyResponse privacy,
        List<String> skills,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProfileResponse from(Profile profile) {
        return new ProfileResponse(
                profile.getId(),
                profile.getUserId(),
                profile.getFullName(),
                profile.getEmail(),
                profile.getPhone(),
                profile.getHeadline(),
                profile.getSummary(),
                profile.getLocation(),
                profile.getAvatarUrl(),
                profile.getAvatarPublicId(),
                profile.getDob(),
                profile.getGender(),
                profile.getAddress(),
                profile.getDesiredJobTitle(),
                profile.getMinDesiredSalary(),
                profile.getMaxDesiredSalary(),
                profile.getCurrency(),
                profile.getDesiredLocation(),
                profile.getDesiredLocations(),
                profile.getYearsOfExperience(),
                profile.getExperienceLevel(),
                profile.getDesiredIndustries(),
                profile.isSalaryNegotiable(),
                profile.getCurrentSeniorityLevels(),
                profile.getEmploymentTypes(),
                profile.getWorkMode(),
                new WorkPreferencesResponse(
                        profile.getWorkPreferences().isHybrid(),
                        profile.getWorkPreferences().isThirteenthMonthSalary(),
                        profile.getWorkPreferences().isHealthInsurance()
                ),
                profile.getJobSearchStatus(),
                new PrivacyResponse(
                        profile.getPrivacy().isSearchable(),
                        profile.getPrivacy().isShowEmail(),
                        profile.getPrivacy().isShowPhone()
                ),
                profile.getSkills(),
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }

    public record PrivacyResponse(
            @JsonProperty("isSearchable") boolean isSearchable,
            boolean showEmail,
            boolean showPhone
    ) {}

    public record WorkPreferencesResponse(
            boolean hybrid,
            boolean thirteenthMonthSalary,
            boolean healthInsurance
    ) {}
}
