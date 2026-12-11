package com.searchjob.application.infrastructure.persistence;

import com.searchjob.application.usecase.gateway.ApplicationCommandStore;
import com.searchjob.application.domain.*;
import org.springframework.stereotype.Component;
import java.util.*;

/** PostgreSQL is the only authoritative store for command invariants. */
@Component
public class JpaApplicationStore implements ApplicationCommandStore {
    private final ApplicationRepository repository;
    public JpaApplicationStore(ApplicationRepository repository) { this.repository = repository; }
    public boolean existsByApplicantIdAndJobId(UUID user, UUID job) { return repository.existsByApplicantIdAndJobId(user, job); }
    public Optional<JobApplication> findById(UUID id) { return repository.findForUpdate(id).map(ApplicationPersistenceMapper::toDomain); }
    public JobApplication saveAndFlush(JobApplication application) {
        var entity = application.getVersion() == null ? new JobApplicationEntity()
                : repository.findById(application.getId()).orElseThrow(ApplicationException::notFound);
        ApplicationPersistenceMapper.update(application, entity);
        entity = repository.saveAndFlush(entity);
        application.setVersion(entity.getVersion());
        return application;
    }
}
