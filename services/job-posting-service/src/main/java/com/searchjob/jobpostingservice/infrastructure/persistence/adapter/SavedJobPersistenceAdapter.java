package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.PageMapping;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.*;
import java.util.*;
import java.time.Instant;

@Component
public class SavedJobPersistenceAdapter implements com.searchjob.jobpostingservice.application.port.SavedJobRepository {
    private final SavedJobRepository repository;
    public SavedJobPersistenceAdapter(SavedJobRepository repository) { this.repository = repository; }
    public int saveIfAbsent(UUID id, UUID userId, UUID jobId, Instant now) { return repository.saveIfAbsent(id, userId, jobId, now); }
    public int remove(UUID userId, UUID jobId) { return repository.remove(userId, jobId); }
    public PageResponse<SavedJob> listVisible(UUID userId, Instant now, int page, int size) {
        var result = repository.findAll((root, query, cb) -> cb.and(cb.equal(root.get("userId"), userId),
                JobSpecifications.visible(root.join("jobPost"), query, cb, now)),
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
        return PageMapping.from(result.map(JobPersistenceMapper::toDomain));
    }
}
