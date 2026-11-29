package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.response.AuditLogResponse;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.out.AuditLogRepository;
import com.searchjob.company.application.service.AuditLogService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies framework policies at the composition boundary; the use case stays framework-free. */
@Service("auditLogService")
public class SpringAuditLogService extends AuditLogService {
    public SpringAuditLogService(AuditLogRepository auditLogRepository) {
        super(auditLogRepository);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<AuditLogResponse> getLogs(String resourceType, UUID actorId, String action, int page, int size) {
        return super.getLogs(resourceType, actorId, action, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public AuditLogResponse getById(UUID id) {
        return super.getById(id);
    }
}
