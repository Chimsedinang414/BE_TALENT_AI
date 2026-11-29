package com.searchjob.application.infrastructure.persistence;

import com.searchjob.application.domain.JobApplication;

final class ApplicationPersistenceMapper {
    private ApplicationPersistenceMapper() {}
    static JobApplication toDomain(JobApplicationEntity source) {
        var target = new JobApplication();
        target.setId(source.getId());
        target.setJobId(source.getJobId());
        target.setCompanyId(source.getCompanyId());
        target.setApplicantId(source.getApplicantId());
        target.setResumeId(source.getResumeId());
        target.setResumeObjectKey(source.getResumeObjectKey());
        target.setResumeFileName(source.getResumeFileName());
        target.setResumeContentType(source.getResumeContentType());
        target.setResumeSizeBytes(source.getResumeSizeBytes());
        target.setResumeVersion(source.getResumeVersion());
        target.setJobSnapshot(source.getJobSnapshot());
        target.setApplicantSnapshot(source.getApplicantSnapshot());
        target.setCoverLetter(source.getCoverLetter());
        target.setStatus(source.getStatus());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        target.setVersion(source.getVersion());
        return target;
    }
    static void update(JobApplication source, JobApplicationEntity target) {
        target.setId(source.getId());
        target.setJobId(source.getJobId());
        target.setCompanyId(source.getCompanyId());
        target.setApplicantId(source.getApplicantId());
        target.setResumeId(source.getResumeId());
        target.setResumeObjectKey(source.getResumeObjectKey());
        target.setResumeFileName(source.getResumeFileName());
        target.setResumeContentType(source.getResumeContentType());
        target.setResumeSizeBytes(source.getResumeSizeBytes());
        target.setResumeVersion(source.getResumeVersion());
        target.setJobSnapshot(source.getJobSnapshot());
        target.setApplicantSnapshot(source.getApplicantSnapshot());
        target.setCoverLetter(source.getCoverLetter());
        target.setStatus(source.getStatus());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        target.setVersion(source.getVersion());
    }
}
