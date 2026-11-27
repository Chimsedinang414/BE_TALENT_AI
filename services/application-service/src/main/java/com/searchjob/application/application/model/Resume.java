package com.searchjob.application.application.model;

import java.util.UUID;

public record Resume(UUID id, UUID userId, String fileUrl, String storageProvider,
        String cloudinaryPublicId, String fileName, String contentType, long sizeBytes, int version) {}
