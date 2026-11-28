package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.response.AuditLogResponse;
import com.searchjob.company.application.model.PageResult;
import java.util.UUID;

public interface AuditLogUseCase {
    PageResult<AuditLogResponse> getLogs(String resourceType, UUID actorId, String action, int page, int size);
    AuditLogResponse getById(UUID id);
}
