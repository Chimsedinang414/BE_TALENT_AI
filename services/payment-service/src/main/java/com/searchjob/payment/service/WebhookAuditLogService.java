package com.searchjob.payment.service;

import com.searchjob.payment.entity.WebhookLog;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service ghi nhận nhật ký Webhook độc lập với transaction nghiệp vụ.
 * Đảm bảo mọi lượt gọi webhook (kể cả giả mạo chữ ký hoặc dữ liệu lỗi) đều được lưu audit trail.
 */
@Service
public class WebhookAuditLogService {

    private static final Logger log = LoggerFactory.getLogger(WebhookAuditLogService.class);

    private final WebhookAuditPersistencePort webhookLogRepository;

    public WebhookAuditLogService(WebhookAuditPersistencePort webhookLogRepository) {
        this.webhookLogRepository = webhookLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WebhookLog recordAuditLog(String provider, String headersJson, String rawPayload,
                                     boolean signatureValid, String ipAddress) {
        try {
            WebhookLog entry = new WebhookLog(provider, headersJson, rawPayload, signatureValid, ipAddress);
            return webhookLogRepository.saveWebhookAudit(entry);
        } catch (Exception e) {
            log.error("Failed to persist webhook audit log for provider {}: {}", provider, e.getMessage());
            return null;
        }
    }
}

