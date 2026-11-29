package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.WebhookAuditLog;

/** Outbound persistence port for webhook audit log persistence. */
public interface WebhookAuditPersistencePort {
    WebhookAuditLog saveWebhookAudit(WebhookAuditLog log);
}
