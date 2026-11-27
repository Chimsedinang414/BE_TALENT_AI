package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import java.util.*;
import java.time.Instant;

public interface SavedJobRepository {
    int saveIfAbsent(UUID id, UUID userId, UUID jobId, Instant now);
    int remove(UUID userId, UUID jobId);
    PageResponse<SavedJob> listVisible(UUID userId, Instant now, int page, int size);
}
