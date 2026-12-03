package com.searchjob.profile.adapter.in.grpc;

import com.searchjob.profile.application.port.in.ApplicationProfileUseCase.Snapshot;
import com.searchjob.profile.domain.model.*;
import com.searchjob.profile.grpc.ProfileServiceProto.*;

/** Keeps nullable fields explicit; application JSON snapshots must retain nulls. */
final class ProfileSnapshotMapper {
    private ProfileSnapshotMapper() {}
    static GetApplicationProfileSnapshotResponse toResponse(Snapshot snapshot) {
        var p = snapshot.profile();
        var candidate = CandidateSnapshot.newBuilder().setUserId(p.getUserId())
                .setFullName(p.getFullName()).setEmail(p.getEmail());
        if (p.getPhone() != null) candidate.setPhone(p.getPhone());
        if (p.getHeadline() != null) candidate.setHeadline(p.getHeadline());
        if (p.getAvatarUrl() != null) candidate.setAvatarUrl(p.getAvatarUrl());
        if (p.getYearsOfExperience() != null) candidate.setYearsOfExperience(p.getYearsOfExperience());
        if (p.getSkills() != null) candidate.addAllSkills(p.getSkills());
        snapshot.educations().forEach(value -> candidate.addEducations(education(value)));
        snapshot.experiences().forEach(value -> candidate.addExperiences(experience(value)));
        snapshot.certificates().forEach(value -> candidate.addCertificates(certificate(value)));
        var r = snapshot.resume();
        var resume = SelectedResume.newBuilder().setId(r.getId()).setUserId(r.getUserId())
                .setFileUrl(r.getFileUrl()).setStorageProvider(r.getStorageProvider()).setCloudinaryPublicId(r.getCloudinaryPublicId())
                .setFileName(r.getFileName()).setContentType(r.getContentType()).setSizeBytes(r.getSizeBytes()).setVersion(r.getVersion());
        return GetApplicationProfileSnapshotResponse.newBuilder().setCandidate(candidate).setResume(resume).build();
    }

    private static EducationSnapshot education(Education value) {
        var result = EducationSnapshot.newBuilder().setId(value.getId()).setUserId(value.getUserId());
        if (value.getSchool() != null) result.setSchool(value.getSchool());
        if (value.getDegree() != null) result.setDegree(value.getDegree());
        if (value.getFieldOfStudy() != null) result.setFieldOfStudy(value.getFieldOfStudy());
        if (value.getDescription() != null) result.setDescription(value.getDescription());
        if (value.getStartDate() != null) result.setStartDate(value.getStartDate().toString());
        if (value.getEndDate() != null) result.setEndDate(value.getEndDate().toString());
        result.setIsStudying(value.isStudying());
        return result.build();
    }

    private static ExperienceSnapshot experience(Experience value) {
        var result = ExperienceSnapshot.newBuilder().setId(value.getId()).setUserId(value.getUserId());
        if (value.getCompany() != null) result.setCompany(value.getCompany());
        if (value.getTitle() != null) result.setTitle(value.getTitle());
        if (value.getLocation() != null) result.setLocation(value.getLocation());
        if (value.getDescription() != null) result.setDescription(value.getDescription());
        if (value.getStartDate() != null) result.setStartDate(value.getStartDate().toString());
        if (value.getEndDate() != null) result.setEndDate(value.getEndDate().toString());
        result.setCurrent(value.isCurrent());
        return result.build();
    }

    private static CertificateSnapshot certificate(Certificate value) {
        var result = CertificateSnapshot.newBuilder().setId(value.getId()).setUserId(value.getUserId());
        if (value.getName() != null) result.setName(value.getName());
        if (value.getIssuer() != null) result.setIssuer(value.getIssuer());
        if (value.getCredentialId() != null) result.setCredentialId(value.getCredentialId());
        if (value.getCredentialUrl() != null) result.setCredentialUrl(value.getCredentialUrl());
        if (value.getAttachmentUrl() != null) result.setAttachmentUrl(value.getAttachmentUrl());
        if (value.getAttachmentFileName() != null) result.setAttachmentFileName(value.getAttachmentFileName());
        if (value.getAttachmentContentType() != null) result.setAttachmentContentType(value.getAttachmentContentType());
        if (value.getIssuedAt() != null) result.setIssuedAt(value.getIssuedAt().toString());
        if (value.getExpiresAt() != null) result.setExpiresAt(value.getExpiresAt().toString());
        return result.build();
    }
}
