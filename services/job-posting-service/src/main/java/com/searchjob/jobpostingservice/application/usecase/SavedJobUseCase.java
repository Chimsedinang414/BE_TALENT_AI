package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.application.port.*;
import java.time.*;
import java.util.UUID;
import com.searchjob.jobpostingservice.application.service.SavedJobService.*;

public interface SavedJobUseCase {
    SavedResult save(UUID userId, UUID jobId);
    void remove(UUID userId, UUID jobId);
    PageResponse<SavedItem> list(UUID userId, int page, int size);
}
