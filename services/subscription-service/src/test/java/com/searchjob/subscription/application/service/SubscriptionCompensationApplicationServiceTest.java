package com.searchjob.subscription.application.service;

import com.searchjob.subscription.application.port.in.RecordFailedActivationCommand;
import com.searchjob.subscription.application.port.out.CompensationOutboxPort;
import com.searchjob.subscription.application.port.out.FailedActivationPersistencePort;
import com.searchjob.subscription.domain.model.FailedActivation;
import com.searchjob.subscription.domain.model.SubscriptionActivationFailed;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionCompensationApplicationServiceTest {

    @Test
    void records_failure_and_enqueues_compensation_once_per_order() {
        FakeFailedActivationPort failedPort = new FakeFailedActivationPort();
        List<SubscriptionActivationFailed> events = new ArrayList<>();
        var service = new SubscriptionCompensationApplicationService(failedPort, events::add);
        UUID orderId = UUID.randomUUID();
        RecordFailedActivationCommand command = command(orderId, "SUBSCRIPTION");

        service.recordFailedActivation(command);
        service.recordFailedActivation(command);

        assertThat(failedPort.saved).hasSize(1);
        assertThat(failedPort.saved.get(0).status()).isEqualTo("COMPENSATION_REQUESTED");
        assertThat(events).hasSize(1);
        assertThat(events.get(0).orderId()).isEqualTo(orderId);
        assertThat(events.get(0).itemType()).isEqualTo("SUBSCRIPTION");
        assertThat(events.get(0).errorCode()).isEqualTo("PLAN_NOT_FOUND");
    }

    @Test
    void records_unparseable_failure_without_enqueuing_compensation() {
        FakeFailedActivationPort failedPort = new FakeFailedActivationPort();
        List<SubscriptionActivationFailed> events = new ArrayList<>();
        var service = new SubscriptionCompensationApplicationService(failedPort, events::add);

        service.recordFailedActivation(command(null, null));

        assertThat(failedPort.saved).singleElement()
                .extracting(FailedActivation::status).isEqualTo("DLQ_UNPARSEABLE");
        assertThat(events).isEmpty();
    }

    @Test
    void ignores_failures_for_other_item_types() {
        FakeFailedActivationPort failedPort = new FakeFailedActivationPort();
        List<SubscriptionActivationFailed> events = new ArrayList<>();
        var service = new SubscriptionCompensationApplicationService(failedPort, events::add);

        service.recordFailedActivation(command(UUID.randomUUID(), "JOB_POSTING"));

        assertThat(failedPort.saved).isEmpty();
        assertThat(events).isEmpty();
    }

    private static RecordFailedActivationCommand command(UUID orderId, String itemType) {
        return new RecordFailedActivationCommand(orderId, 123L, UUID.randomUUID(), itemType,
                "BASIC", BigDecimal.valueOf(499000), "VND", "MOMO",
                "PLAN_NOT_FOUND", "Missing plan", "{}");
    }

    private static final class FakeFailedActivationPort implements FailedActivationPersistencePort {
        private final List<FailedActivation> saved = new ArrayList<>();

        @Override
        public Optional<FailedActivation> findByOrderId(UUID orderId) {
            return saved.stream().filter(record -> orderId.equals(record.orderId())).findFirst();
        }

        @Override
        public FailedActivation save(FailedActivation failedActivation) {
            saved.add(failedActivation);
            return failedActivation;
        }
    }
}
