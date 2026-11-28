package com.searchjob.payment.application.service;

import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import com.searchjob.payment.domain.model.WebhookAuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Persists webhook audit trails in an independent transaction so rejected or failed
 * webhooks are still preserved for security auditing.
 */
public class WebhookAuditApplicationService {

    private static final Logger log = LoggerFactory.getLogger(WebhookAuditApplicationService.class);

    private final WebhookAuditPersistencePort webhookLogRepository;
    private final TransactionPort transactionPort;

    public WebhookAuditApplicationService(WebhookAuditPersistencePort webhookLogRepository,
                                          TransactionPort transactionPort) {
        this.webhookLogRepository = webhookLogRepository;
        this.transactionPort = transactionPort != null ? transactionPort : TransactionPort.direct();
    }

    public WebhookAuditLog recordAuditLog(String provider, String headersJson, String rawPayload,
                                          boolean signatureValid, String ipAddress) {
        if (webhookLogRepository == null) {
            return null;
        }
        return transactionPort.inNewTransaction(() -> {
            try {
                WebhookAuditLog entry = new WebhookAuditLog(provider, headersJson, rawPayload, signatureValid, ipAddress);
                return webhookLogRepository.saveWebhookAudit(entry);
            } catch (Exception e) {
                log.error("Failed to persist webhook audit log for provider {}: {}", provider, e.getMessage());
                return null;
            }
        });
    }
}
