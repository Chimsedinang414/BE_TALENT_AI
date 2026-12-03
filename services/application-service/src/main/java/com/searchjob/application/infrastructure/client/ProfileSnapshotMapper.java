package com.searchjob.application.infrastructure.client;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.gateway.ProfileGateway.ApplicationProfile;
import com.searchjob.application.usecase.model.Resume;
import com.searchjob.profile.grpc.ProfileServiceProto.*;
import java.util.*;

final class ProfileSnapshotMapper {
    private ProfileSnapshotMapper() {}
    static ApplicationProfile fromResponse(GetApplicationProfileSnapshotResponse response, UUID resumeId, UUID user) {
        if (!response.hasCandidate() || !response.hasResume()) throw ApplicationException.unavailable("Profile Service");
        var c = response.getCandidate();
        var r = response.getResume();
        if (!sameId(c.getUserId(), user) || !sameId(r.getUserId(), user)
                || !sameId(r.getId(), resumeId)) throw ApplicationException.unavailable("Profile Service");
        if (c.getFullName().isBlank() || c.getEmail().isBlank())
            throw new ApplicationException(ApplicationException.Kind.INVALID_INPUT, "PROFILE_INCOMPLETE", "Complete your name and email before applying");
        var resume = new Resume(resumeId, user, r.getFileUrl(), r.getStorageProvider(), r.getCloudinaryPublicId(),
                r.getFileName(), r.getContentType(), r.getSizeBytes(), r.getVersion());
        var candidate = new LinkedHashMap<String, Object>();
        candidate.put("userId", user.toString());
        candidate.put("fullName", c.getFullName());
        candidate.put("email", c.getEmail());
        candidate.put("phone", c.hasPhone() ? c.getPhone() : null);
        candidate.put("headline", c.hasHeadline() ? c.getHeadline() : null);
        candidate.put("avatarUrl", c.hasAvatarUrl() ? c.getAvatarUrl() : null);
        candidate.put("yearsOfExperience", c.hasYearsOfExperience() ? c.getYearsOfExperience() : null);
        candidate.put("skills", List.copyOf(c.getSkillsList()));
        candidate.put("educations", c.getEducationsList().stream().map(value -> education(value, user)).toList());
        candidate.put("experiences", c.getExperiencesList().stream().map(value -> experience(value, user)).toList());
        candidate.put("certificates", c.getCertificatesList().stream().map(value -> certificate(value, user)).toList());
        return new ApplicationProfile(resume, candidate);
    }
    private static Map<String, Object> detail(String id, String owner, UUID user) {
        if (!sameId(owner, user)) throw ApplicationException.unavailable("Profile Service");
        var result = new LinkedHashMap<String, Object>();
        result.put("id", id);
        result.put("userId", user.toString());
        return result;
    }

    private static boolean sameId(String value, UUID expected) {
        try { return expected.equals(UUID.fromString(value)); }
        catch (IllegalArgumentException ex) { return false; }
    }

    private static Map<String, Object> education(EducationSnapshot value, UUID user) {
        var result = detail(value.getId(), value.getUserId(), user);
        result.put("school", value.hasSchool() ? value.getSchool() : null);
        result.put("degree", value.hasDegree() ? value.getDegree() : null);
        result.put("fieldOfStudy", value.hasFieldOfStudy() ? value.getFieldOfStudy() : null);
        result.put("description", value.hasDescription() ? value.getDescription() : null);
        result.put("startDate", value.hasStartDate() ? value.getStartDate() : null);
        result.put("endDate", value.hasEndDate() ? value.getEndDate() : null);
        result.put("isStudying", value.getIsStudying());
        return result;
    }

    private static Map<String, Object> experience(ExperienceSnapshot value, UUID user) {
        var result = detail(value.getId(), value.getUserId(), user);
        result.put("company", value.hasCompany() ? value.getCompany() : null);
        result.put("title", value.hasTitle() ? value.getTitle() : null);
        result.put("location", value.hasLocation() ? value.getLocation() : null);
        result.put("description", value.hasDescription() ? value.getDescription() : null);
        result.put("startDate", value.hasStartDate() ? value.getStartDate() : null);
        result.put("endDate", value.hasEndDate() ? value.getEndDate() : null);
        result.put("current", value.getCurrent());
        return result;
    }

    private static Map<String, Object> certificate(CertificateSnapshot value, UUID user) {
        var result = detail(value.getId(), value.getUserId(), user);
        result.put("name", value.hasName() ? value.getName() : null);
        result.put("issuer", value.hasIssuer() ? value.getIssuer() : null);
        result.put("credentialId", value.hasCredentialId() ? value.getCredentialId() : null);
        result.put("credentialUrl", value.hasCredentialUrl() ? value.getCredentialUrl() : null);
        result.put("attachmentUrl", value.hasAttachmentUrl() ? value.getAttachmentUrl() : null);
        result.put("attachmentFileName", value.hasAttachmentFileName() ? value.getAttachmentFileName() : null);
        result.put("attachmentContentType", value.hasAttachmentContentType() ? value.getAttachmentContentType() : null);
        result.put("issuedAt", value.hasIssuedAt() ? value.getIssuedAt() : null);
        result.put("expiresAt", value.hasExpiresAt() ? value.getExpiresAt() : null);
        return result;
    }
}
