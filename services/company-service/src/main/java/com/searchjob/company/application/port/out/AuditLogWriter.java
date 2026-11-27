package com.searchjob.company.application.port.out;

import com.searchjob.company.application.model.RequestContext;
import java.util.UUID;

public interface AuditLogWriter {
    void record(UUID actorId, String actorRole, String action, String resourceType,
                String resourceId, String description, Object oldValue, Object newValue, RequestContext request);
}
