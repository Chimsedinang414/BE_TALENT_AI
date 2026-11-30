package com.searchjob.company.adapter.out.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.out.persistence.entity.AuditLog;
import com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.out.AuditLogWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersistentAuditLogWriter implements AuditLogWriter {
    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;
    public PersistentAuditLogWriter(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }
    @Transactional
    public void record(UUID actorId, String actorRole, String action, String resourceType,
                       String resourceId, String description, Object oldValue, Object newValue,
                       RequestContext request) {
        try {
            AuditLog auditLog = new AuditLog();
            auditLog.setActorId(actorId);
            auditLog.setActorRole(actorRole);
            auditLog.setAction(action);
            auditLog.setResourceType(resourceType);
            auditLog.setResourceId(resourceId);
            auditLog.setDescription(description);

            if (oldValue != null) {
                auditLog.setOldValue(oldValue instanceof String s ? s : objectMapper.writeValueAsString(oldValue));
            }
            if (newValue != null) {
                auditLog.setNewValue(newValue instanceof String s ? s : objectMapper.writeValueAsString(newValue));
            }

            if (request != null) {
                auditLog.setIpAddress(request.ipAddress());
                auditLog.setUserAgent(request.userAgent());
            }

            auditLogRepository.save(auditLog);
        } catch (Exception e) {
            // Audit history is part of the business transaction. Never commit an
            // administrative action when its history could not be recorded.
            throw new IllegalStateException("Could not persist audit history for " + action, e);
        }
    }

}
