package com.searchjob.application.usecase.gateway;

import com.searchjob.application.usecase.model.Resume;
import java.util.Map;
import java.util.UUID;

public interface ProfileGateway {
    record ApplicationProfile(Resume resume, Map<String, Object> candidateSnapshot) {}
    ApplicationProfile applicationSnapshot(UUID resumeId, UUID userId, String bearer);
    UUID ownCompany(String bearer);
}
