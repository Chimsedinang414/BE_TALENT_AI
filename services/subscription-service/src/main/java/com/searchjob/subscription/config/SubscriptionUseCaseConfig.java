package com.searchjob.subscription.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.adapter.in.messaging.PaymentEventConsumer;
import com.searchjob.subscription.adapter.in.scheduler.SubscriptionExpirationScheduler;
import com.searchjob.subscription.adapter.in.security.InternalApiSecretFilter;
import com.searchjob.subscription.adapter.in.web.InternalUsageWebAdapter;
import com.searchjob.subscription.adapter.in.web.PlanWebAdapter;
import com.searchjob.subscription.adapter.in.web.SubscriptionWebAdapter;
import com.searchjob.subscription.adapter.out.messaging.CompensationOutboxAdapter;
import com.searchjob.subscription.adapter.out.messaging.SubscriptionLifecycleOutboxAdapter;
import com.searchjob.subscription.adapter.out.persistence.PlanPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.FailedActivationPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.ProcessedEventPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.SpringTransactionAdapter;
import com.searchjob.subscription.adapter.out.persistence.SubscriptionPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.UsageCounterPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.repository.FailedActivationRepository;
import com.searchjob.subscription.application.service.PlanApplicationService;
import com.searchjob.subscription.application.service.SubscriptionCompensationApplicationService;
import com.searchjob.subscription.application.service.SubscriptionApplicationService;
import com.searchjob.subscription.application.service.UsageApplicationService;
import com.searchjob.subscription.adapter.out.persistence.repository.PlanRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.ProcessedEventRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.SubscriptionRepository;
import com.searchjob.subscription.adapter.out.persistence.repository.UsageCounterRepository;
import com.searchjob.subscription.application.port.in.PlanUseCase;
import com.searchjob.subscription.application.port.in.SubscriptionCompensationUseCase;
import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import com.searchjob.subscription.application.port.in.UsageUseCase;
import com.searchjob.subscription.application.port.out.CompensationOutboxPort;
import com.searchjob.subscription.application.port.out.FailedActivationPersistencePort;
import com.searchjob.subscription.application.port.out.PlanRepositoryPort;
import com.searchjob.subscription.application.port.out.ProcessedEventRepositoryPort;
import com.searchjob.subscription.application.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.application.port.out.SubscriptionLifecycleOutboxPort;
import com.searchjob.subscription.application.port.out.TransactionPort;
import com.searchjob.subscription.application.port.out.UsageCounterRepositoryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Composition root: wires ports, adapters, and application services together.
 *
 * <p>Application services have NO Spring annotations — they are plain Java.
 * Spring dependency injection happens exclusively here.
 */
@Configuration
public class SubscriptionUseCaseConfig {

    // ── Outbound persistence adapters ────────────────────────────────────────

    @Bean
    public PlanRepositoryPort planRepositoryPort(PlanRepository planRepository) {
        return new PlanPersistenceAdapter(planRepository);
    }

    @Bean
    public SubscriptionRepositoryPort subscriptionRepositoryPort(
            SubscriptionRepository subscriptionRepository, PlanRepository planRepository) {
        return new SubscriptionPersistenceAdapter(subscriptionRepository, planRepository);
    }

    @Bean
    public UsageCounterRepositoryPort usageCounterRepositoryPort(
            UsageCounterRepository usageCounterRepository, SubscriptionRepository subscriptionRepository) {
        return new UsageCounterPersistenceAdapter(usageCounterRepository, subscriptionRepository);
    }

    @Bean
    public ProcessedEventRepositoryPort processedEventRepositoryPort(ProcessedEventRepository processedEventRepository) {
        return new ProcessedEventPersistenceAdapter(processedEventRepository);
    }

    @Bean
    public FailedActivationPersistencePort failedActivationPersistencePort(
            FailedActivationRepository failedActivationRepository) {
        return new FailedActivationPersistenceAdapter(failedActivationRepository);
    }

    @Bean
    public CompensationOutboxPort compensationOutboxPort(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        return new CompensationOutboxAdapter(jdbcTemplate, objectMapper);
    }

    @Bean
    public TransactionPort transactionPort(PlatformTransactionManager transactionManager) {
        return new SpringTransactionAdapter(transactionManager);
    }

    @Bean
    public SubscriptionLifecycleOutboxPort subscriptionLifecycleOutboxPort(
            JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        return new SubscriptionLifecycleOutboxAdapter(jdbcTemplate, objectMapper);
    }

    // ── Application services (pure Java — no Spring annotations inside) ─────

    @Bean
    public PlanUseCase planUseCase(PlanRepositoryPort planRepositoryPort) {
        return new PlanApplicationService(planRepositoryPort);
    }

    @Bean
    public SubscriptionUseCase subscriptionUseCase(
            SubscriptionRepositoryPort subscriptionRepositoryPort,
            PlanRepositoryPort planRepositoryPort,
            UsageCounterRepositoryPort usageCounterRepositoryPort,
            ProcessedEventRepositoryPort processedEventRepositoryPort,
            SubscriptionLifecycleOutboxPort subscriptionLifecycleOutboxPort,
            TransactionPort transactionPort) {
        return new SubscriptionApplicationService(
                subscriptionRepositoryPort, planRepositoryPort,
                usageCounterRepositoryPort, processedEventRepositoryPort,
                subscriptionLifecycleOutboxPort, transactionPort);
    }

    @Bean
    public UsageUseCase usageUseCase(
            SubscriptionRepositoryPort subscriptionRepositoryPort,
            UsageCounterRepositoryPort usageCounterRepositoryPort,
            TransactionPort transactionPort) {
        return new UsageApplicationService(subscriptionRepositoryPort, usageCounterRepositoryPort, transactionPort);
    }

    @Bean
    public SubscriptionCompensationUseCase subscriptionCompensationUseCase(
            FailedActivationPersistencePort failedActivationPersistencePort,
            CompensationOutboxPort compensationOutboxPort) {
        return new SubscriptionCompensationApplicationService(
                failedActivationPersistencePort, compensationOutboxPort);
    }

    // ── Inbound web adapters ─────────────────────────────────────────────────

    @Bean
    public PlanWebAdapter planWebAdapter(PlanUseCase planUseCase) {
        return new PlanWebAdapter(planUseCase);
    }

    @Bean
    public SubscriptionWebAdapter subscriptionWebAdapter(SubscriptionUseCase subscriptionUseCase) {
        return new SubscriptionWebAdapter(subscriptionUseCase);
    }

    @Bean
    public InternalUsageWebAdapter internalUsageWebAdapter(UsageUseCase usageUseCase) {
        return new InternalUsageWebAdapter(usageUseCase);
    }

    // ── Inbound scheduler adapter ────────────────────────────────────────────

    @Bean
    public SubscriptionExpirationScheduler subscriptionExpirationScheduler(SubscriptionUseCase subscriptionUseCase) {
        return new SubscriptionExpirationScheduler(subscriptionUseCase);
    }

    // ── Inbound messaging adapter ────────────────────────────────────────────

    @Bean
    public PaymentEventConsumer paymentEventConsumer(SubscriptionUseCase subscriptionUseCase,
                                                      ObjectMapper objectMapper) {
        return new PaymentEventConsumer(subscriptionUseCase, objectMapper);
    }

    // ── Security: Internal API secret filter [Fix C-04-sub] ─────────────────

    @Bean
    public InternalApiSecretFilter internalApiSecretFilter(
            @Value("${subscription.internal.api-secret:}") String internalApiSecret) {
        return new InternalApiSecretFilter(internalApiSecret);
    }
}
