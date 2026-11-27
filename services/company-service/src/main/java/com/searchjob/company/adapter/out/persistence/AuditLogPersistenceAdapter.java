package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.out.AuditLogRepository;
import com.searchjob.company.domain.model.AuditLog;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class AuditLogPersistenceAdapter implements AuditLogRepository {
    private final com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository repository;
    private final EntityManager em;
    public AuditLogPersistenceAdapter(com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository repository, EntityManager em) {
        this.repository = repository;
        this.em = em;
    }

    @Override
    public Optional<AuditLog> findById(UUID id) {
        return repository.findById(id).map(PersistenceMapper::toDomain);
    }

    @Override
    public PageResult<AuditLog> search(String resourceType, UUID actorId, String action, PageQuery query) {
        org.springframework.data.jpa.domain.Specification<com.searchjob.company.adapter.out.persistence.entity.AuditLog> spec = (root, q, cb) -> cb.conjunction();
        if (resourceType != null && !resourceType.isBlank()) spec = spec.and((root, q, cb) -> cb.equal(root.get("resourceType"), resourceType.trim()));
        if (actorId != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("actorId"), actorId));
        if (action != null && !action.isBlank()) spec = spec.and((root, q, cb) -> cb.equal(root.get("action"), action.trim()));
        return PageMapping.result(repository.findAll(spec, PageMapping.pageable(query)), query, PersistenceMapper::toDomain);
    }
}
