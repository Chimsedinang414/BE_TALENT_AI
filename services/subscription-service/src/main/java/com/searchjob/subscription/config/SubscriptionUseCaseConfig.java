package com.searchjob.subscription.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.adapter.in.messaging.PaymentEventConsumer;
import com.searchjob.subscription.adapter.in.scheduler.SubscriptionExpirationScheduler;
import com.searchjob.subscription.adapter.in.security.InternalApiSecretFilter;
import com.searchjob.subscription.adapter.in.web.InternalUsageWebAdapter;
import com.searchjob.subscription.adapter.in.web.PlanWebAdapter;
import com.searchjob.subscription.adapter.in.web.SubscriptionWebAdapter;
import com.searchjob.subscription.adapter.out.persistence.PlanPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.ProcessedEventPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.SubscriptionPersistenceAdapter;
import com.searchjob.subscription.adapter.out.persistence.UsageCounterPersistenceAdapter;
import com.searchjob.subscription.application.service.PlanApplicationService;
import com.searchjob.subscription.application.service.SubscriptionApplicationService;
import com.searchjob.subscription.application.service.UsageApplicationService;
import com.searchjob.subscription.domain.port.in.PlanUseCase;
import com.searchjob.subscription.domain.port.in.SubscriptionUseCase;
import com.searchjob.subscription.domain.port.in.UsageUseCase;
import com.searchjob.subscription.domain.port.out.PlanRepositoryPort;
import com.searchjob.subscription.domain.port.out.ProcessedEventRepositoryPort;
import com.searchjob.subscription.domain.port.out.SubscriptionRepositoryPort;
import com.searchjob.subscription.domain.port.out.UsageCounterRepositoryPort;
import com.searchjob.subscription.repository.PlanRepository;
import com.searchjob.subscription.repository.ProcessedEventRepository;
import com.searchjob.subscription.repository.SubscriptionRepository;
import com.searchjob.subscription.repository.UsageCounterRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
    public SubscriptionRepositoryPort subscriptionRepositoryPort(SubscriptionRepository subscriptionRepository) {
        return new SubscriptionPersistenceAdapter(subscriptionRepository);
    }

    @Bean
    public UsageCounterRepositoryPort usageCounterRepositoryPort(UsageCounterRepository usageCounterRepository) {
        return new UsageCounterPersistenceAdapter(usageCounterRepository);
    }

    @Bean
    public ProcessedEventRepositoryPort processedEventRepositoryPort(ProcessedEventRepository processedEventRepository) {
        return new ProcessedEventPersistenceAdapter(processedEventRepository);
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
            ProcessedEventRepositoryPort processedEventRepositoryPort) {
        return new SubscriptionApplicationService(
                subscriptionRepositoryPort, planRepositoryPort,
                usageCounterRepositoryPort, processedEventRepositoryPort);
    }

    @Bean
    public UsageUseCase usageUseCase(
            SubscriptionRepositoryPort subscriptionRepositoryPort,
            UsageCounterRepositoryPort usageCounterRepositoryPort) {
        return new UsageApplicationService(subscriptionRepositoryPort, usageCounterRepositoryPort);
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
