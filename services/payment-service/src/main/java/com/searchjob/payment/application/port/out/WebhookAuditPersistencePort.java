package com.searchjob.payment.application.port.out;

import com.searchjob.payment.entity.WebhookLog;

public interface WebhookAuditPersistencePort {
    WebhookLog saveWebhookAudit(WebhookLog log);
}
