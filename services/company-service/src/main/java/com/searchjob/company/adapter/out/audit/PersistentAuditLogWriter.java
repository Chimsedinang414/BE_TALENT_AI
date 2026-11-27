package com.searchjob.company.adapter.out.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.out.persistence.entity.AuditLog;
import com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.out.AuditLogWriter;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersistentAuditLogWriter implements AuditLogWriter {
    private static final Logger log = LoggerFactory.getLogger(PersistentAuditLogWriter.class);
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
            log.warn("Failed to write audit log for action {} on resource {}: {}", action, resourceType, e.getMessage());
        }
    }

}
