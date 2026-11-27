package com.searchjob.application.adapter.out.persistence;

import com.searchjob.application.application.port.out.ApplicationStore;
import com.searchjob.application.application.model.Responses.*;
import com.searchjob.application.domain.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class JpaApplicationStore implements ApplicationStore {
    private final ApplicationRepository repository;
    private final JdbcTemplate jdbc;
    public JpaApplicationStore(ApplicationRepository repository, JdbcTemplate jdbc) {
        this.repository = repository; this.jdbc = jdbc;
    }
    public boolean existsByApplicantIdAndJobId(UUID user, UUID job) { return repository.existsByApplicantIdAndJobId(user, job); }
    public boolean existsByJobId(UUID job) { return repository.existsByJobId(job); }
    public boolean existsByJobIdAndCompanyId(UUID job, UUID company) { return repository.existsByJobIdAndCompanyId(job, company); }
    public Optional<JobApplication> findById(UUID id) { return repository.findById(id).map(ApplicationPersistenceMapper::toDomain); }
    public JobApplication saveAndFlush(JobApplication application) {
        // Reuse the managed entity for updates, preserving Hibernate optimistic locking.
        var entity = application.getVersion() == null ? new JobApplicationEntity()
                : repository.findById(application.getId()).orElseThrow(ApplicationException::notFound);
        ApplicationPersistenceMapper.update(application, entity);
        entity = repository.saveAndFlush(entity);
        application.setVersion(entity.getVersion());
        return application;
    }
    public PageData<ApplicationView> list(UUID applicant, UUID job, UUID company, ApplicationStatus status, int page, int size) {
        Specification<JobApplicationEntity> spec = (r,q,c) -> c.conjunction();
        if (applicant != null) spec = spec.and((r,q,c) -> c.equal(r.get("applicantId"), applicant));
        if (job != null) spec = spec.and((r,q,c) -> c.equal(r.get("jobId"), job));
        if (company != null) spec = spec.and((r,q,c) -> c.equal(r.get("companyId"), company));
        if (status != null) spec = spec.and((r,q,c) -> c.equal(r.get("status"), status));
        var result = repository.findAll(spec, PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new PageData<>(result.getContent().stream().map(ApplicationPersistenceMapper::toDomain)
                .map(ApplicationView::from).toList(), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }
    public List<History> history(UUID id) {
        return jdbc.query("SELECT * FROM application.status_history WHERE application_id=? ORDER BY application_version",
                (rs, row) -> new History(rs.getObject("id", UUID.class), rs.getString("previous_status"), rs.getString("new_status"),
                        rs.getObject("changed_by", UUID.class), rs.getString("note"), rs.getTimestamp("created_at").toInstant(), rs.getLong("application_version")), id);
    }
}
