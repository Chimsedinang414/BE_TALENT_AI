package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.out.UserReportRepository;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import com.searchjob.company.domain.model.UserReport;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class UserReportPersistenceAdapter implements UserReportRepository {
    private final com.searchjob.company.adapter.out.persistence.repository.UserReportRepository repository;
    private final EntityManager em;
    public UserReportPersistenceAdapter(com.searchjob.company.adapter.out.persistence.repository.UserReportRepository repository, EntityManager em) {
        this.repository = repository;
        this.em = em;
    }

    @Override
    public Optional<UserReport> findById(UUID id) {
        return repository.findById(id).map(PersistenceMapper::toDomain);
    }

    @Override
    @Transactional
    public UserReport save(UserReport report) {
        return PersistenceMapper.toDomain(repository.save(PersistenceMapper.toEntity(report, em)));
    }

    @Override
    public Optional<UserReport> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).map(PersistenceMapper::toDomain);
    }

    @Override
    public PageResult<UserReport> findByReporterUserIdOrderByCreatedAtDesc(UUID userId, PageQuery query) {
        return PageMapping.result(repository.findByReporterUserIdOrderByCreatedAtDesc(userId, PageMapping.pageable(query)), query, PersistenceMapper::toDomain);
    }

    @Override
    public boolean existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(UUID userId, ReportTargetType targetType, String targetId, ReportStatus status) {
        return repository.existsByReporterUserIdAndTargetTypeAndTargetIdAndStatus(userId, targetType, targetId, status);
    }

    @Override
    public PageResult<UserReport> search(ReportTargetType targetType, ReportStatus status, PageQuery query) {
        org.springframework.data.jpa.domain.Specification<com.searchjob.company.adapter.out.persistence.entity.UserReport> spec = (root, q, cb) -> cb.conjunction();
        if (targetType != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("targetType"), targetType));
        if (status != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
        return PageMapping.result(repository.findAll(spec, PageMapping.pageable(query)), query, PersistenceMapper::toDomain);
    }
}
