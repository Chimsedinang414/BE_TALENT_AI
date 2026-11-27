package com.searchjob.company.application.port.out;

import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.AuditLog;
import java.util.Optional;
import java.util.UUID;

public interface AuditLogRepository {
    Optional<AuditLog> findById(UUID id);
    PageResult<AuditLog> search(String resourceType, UUID actorId, String action, PageQuery query);
}
