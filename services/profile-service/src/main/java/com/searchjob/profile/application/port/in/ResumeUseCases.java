package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.Resume;

import java.util.List;

/** Inbound port for managing candidate resumes (CVs), versions, and default selection. */
public interface ResumeUseCases {

    List<Resume> listResumes(String userId);

    List<Resume> listResumeVersions(String userId, String cvId);

    Resume getCandidateResume(String userId, String id);

    Resume getResumeForRecruiter(String id);

    Resume uploadResume(String userId, FilePayload file, String cvId);

    Resume updateResumeMetadata(String userId, String id, UpdateResumeMetadataCommand command);

    Resume replaceResumeFile(String userId, String id, FilePayload file, String title);

    void setDefaultResume(String userId, String id);

    void deleteResume(String userId, String id);
}
