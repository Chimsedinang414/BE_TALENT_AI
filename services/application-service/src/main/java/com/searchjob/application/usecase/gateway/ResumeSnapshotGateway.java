package com.searchjob.application.usecase.gateway;

import com.searchjob.application.usecase.model.ResumeReference;
import com.searchjob.application.usecase.model.Resume;
import com.searchjob.application.usecase.model.UseCaseResults.Download;
import java.util.UUID;

public interface ResumeSnapshotGateway {
    String copy(UUID applicationId, UUID applicant, Resume resume);
    void discard(String key);
    Download download(ResumeReference resume);
}
