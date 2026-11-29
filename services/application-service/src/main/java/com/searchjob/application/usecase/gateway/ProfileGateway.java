package com.searchjob.application.usecase.gateway;

import com.searchjob.application.usecase.model.Resume;
import java.util.Map;
import java.util.UUID;

public interface ProfileGateway {
    Resume resume(UUID resumeId, UUID userId, String bearer);
    Map<String, Object> candidateSnapshot(UUID userId, String bearer);
    UUID ownCompany(String bearer);
}
