package com.searchjob.payment.config;

import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.application.port.in.PricingUseCase;
import com.searchjob.payment.application.port.in.ProcessOutboxUseCase;
import com.searchjob.payment.application.port.in.ReconcileExpiredOrdersUseCase;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.application.port.out.EventPayloadSerializerPort;
import com.searchjob.payment.application.port.out.IdempotencyPersistencePort;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.application.port.out.OutboxPersistencePort;
import com.searchjob.payment.application.port.out.PaymentEventPublisherPort;
import com.searchjob.payment.application.port.out.PaymentGatewayResolverPort;
import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.application.port.out.SubscriptionPlanCatalogPort;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.application.port.out.TransactionPort;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import com.searchjob.payment.application.service.OrderApplicationService;
import com.searchjob.payment.application.service.OutboxRelayApplicationService;
import com.searchjob.payment.application.service.PaymentWebhookApplicationService;
import com.searchjob.payment.application.service.PendingOrderReconciliationService;
import com.searchjob.payment.application.service.PricingApplicationService;
import com.searchjob.payment.application.service.RefundApplicationService;
import com.searchjob.payment.application.service.WebhookAuditApplicationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Composition root wiring pure application services to Spring infrastructure adapters.
 * Keeps {@code com.searchjob.payment.application} completely free of Spring annotations.
 */
@Configuration
public class PaymentUseCaseConfig {

    @Bean
    public PricingUseCase pricingUseCase(ObjectProvider<SubscriptionPlanCatalogPort> catalogPortProvider) {
        return new PricingApplicationService(catalogPortProvider.getIfAvailable());
    }

    @Bean
    public OrderUseCases orderUseCases(
            OrderPersistencePort orderRepository,
            PaymentGatewayResolverPort gatewayResolver,
            PricingUseCase pricingUseCase,
            com.searchjob.payment.application.port.out.CompanyOwnershipPort companyOwnership,
            SubscriptionPlanCatalogPort planCatalog,
            ObjectProvider<IdempotencyPersistencePort> idempotencyPortProvider,
            ObjectProvider<TransactionPersistencePort> transactionPortProvider,
            EventPayloadSerializerPort payloadSerializer,
            TransactionPort transactionPort,
            @Value("${payment.order-expiry-minutes:15}") int orderExpiryMinutes) {
        return new OrderApplicationService(
                orderRepository,
                gatewayResolver,
                pricingUseCase,
                idempotencyPortProvider.getIfAvailable(),
                transactionPortProvider.getIfAvailable(),
                payloadSerializer,
                transactionPort,
                orderExpiryMinutes
        ).withCompanyCatalog(companyOwnership, planCatalog);
    }

    @Bean
    public WebhookAuditApplicationService webhookAuditApplicationService(
            WebhookAuditPersistencePort webhookAuditPort,
            TransactionPort transactionPort) {
        return new WebhookAuditApplicationService(webhookAuditPort, transactionPort);
    }

    @Bean
    public PaymentWebhookUseCase paymentWebhookUseCase(
            OrderPersistencePort orderRepository,
            TransactionPersistencePort transactionRepository,
            OutboxPersistencePort outboxRepository,
            WebhookAuditApplicationService webhookAuditService,
            PaymentGatewayResolverPort gatewayResolver,
            EventPayloadSerializerPort payloadSerializer,
            TransactionPort transactionPort,
            ObjectProvider<WebhookSecurityProperties> webhookSecurityProvider) {
        WebhookSecurityProperties security = webhookSecurityProvider.getIfAvailable();
        return new PaymentWebhookApplicationService(
                orderRepository,
                transactionRepository,
                outboxRepository,
                webhookAuditService,
                gatewayResolver,
                payloadSerializer,
                transactionPort,
                security != null ? security.getNormalizedAllowedIps() : java.util.Set.of(),
                security != null ? security.getReplayWindowSeconds() : 0L,
                security != null ? security.getExpiryGraceSeconds() : 300L
        );
    }

    @Bean
    public RefundUseCases refundUseCases(
            OrderPersistencePort orderRepository,
            TransactionPersistencePort transactionRepository,
            RefundPersistencePort refundRepository,
            OutboxPersistencePort outboxRepository,
            PaymentGatewayResolverPort gatewayResolver,
            EventPayloadSerializerPort payloadSerializer,
            TransactionPort transactionPort) {
        return new RefundApplicationService(
                orderRepository,
                transactionRepository,
                refundRepository,
                outboxRepository,
                gatewayResolver,
                payloadSerializer,
                transactionPort
        );
    }

    @Bean
    public ProcessOutboxUseCase processOutboxUseCase(
            OutboxPersistencePort outboxRepository,
            PaymentEventPublisherPort eventPublisher,
            TransactionPort transactionPort,
            @Value("${payment.outbox.max-retries:5}") int maxRetries,
            @Value("${payment.outbox.retention-days:30}") int retentionDays) {
        return new OutboxRelayApplicationService(
                outboxRepository, eventPublisher, transactionPort, maxRetries, retentionDays);
    }

    @Bean
    public ReconcileExpiredOrdersUseCase reconcileExpiredOrdersUseCase(
            OrderPersistencePort orderRepository,
            PaymentGatewayResolverPort gatewayResolver,
            PaymentWebhookUseCase paymentWebhookUseCase,
            TransactionPort transactionPort) {
        return new PendingOrderReconciliationService(
                orderRepository,
                gatewayResolver,
                paymentWebhookUseCase,
                transactionPort
        );
    }
}
