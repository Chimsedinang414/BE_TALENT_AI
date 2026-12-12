package com.searchjob.application.usecase.gateway;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.*;
import java.time.Instant;
import java.util.*;

/** Command-side operations only. Every method is called within UnitOfWork. */
public interface InterviewStore {
    Optional<Interview> find(UUID id);
    void lockCandidate(UUID applicantId);
    boolean overlaps(Interview interview);
    void save(Interview interview);
    void history(History history);
    void event(Interview interview, Interview previous, String type, UUID actor, UUID correlation, Instant now);
    List<Interview> scheduled(UUID applicationId);
    boolean hasCompletedPassed(UUID applicationId);
    Optional<Interview> replay(UUID actor, String key, String fingerprint);
    void remember(UUID actor, String key, String fingerprint, Interview response);
}
