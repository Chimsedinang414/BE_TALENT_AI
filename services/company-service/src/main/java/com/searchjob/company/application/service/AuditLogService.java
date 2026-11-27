package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.response.AuditLogResponse;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.in.AuditLogUseCase;
import com.searchjob.company.application.port.out.AuditLogRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.AuditLog;
import java.util.UUID;

public class AuditLogService implements AuditLogUseCase {

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public PageResult<AuditLogResponse> getLogs(String resourceType, UUID actorId, String action, int page, int size) {
        PageQuery pageable = PageQuery.of(page, size, "-createdAt");
        return auditLogRepository.search(resourceType, actorId, action, pageable).map(this::toResponse);
    }

    public AuditLogResponse getById(UUID id) {
        return auditLogRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "AUDIT_LOG_NOT_FOUND", "Audit log record not found"));
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getActorId(),
                log.getActorRole(),
                log.getAction(),
                log.getResourceType(),
                log.getResourceId(),
                log.getDescription(),
                log.getOldValue(),
                log.getNewValue(),
                log.getIpAddress(),
                log.getUserAgent(),
                log.getCreatedAt()
        );
    }
}
