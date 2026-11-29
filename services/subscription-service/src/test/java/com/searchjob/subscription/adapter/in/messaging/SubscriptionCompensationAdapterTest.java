package com.searchjob.subscription.adapter.in.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.application.port.in.RecordFailedActivationCommand;
import com.searchjob.subscription.application.port.in.SubscriptionCompensationUseCase;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionCompensationAdapterTest {

    @Test
    void converts_failed_payment_payload_and_exception_to_application_command() {
        AtomicReference<RecordFailedActivationCommand> received = new AtomicReference<>();
        SubscriptionCompensationUseCase useCase = received::set;
        SubscriptionCompensationAdapter adapter =
                new SubscriptionCompensationAdapter(useCase, new ObjectMapper().findAndRegisterModules());
        String payload = """
                {
                  "eventType": "payment.completed",
                  "orderId": "f57d6a80-172c-4c54-a3f7-e7756ac0dacf",
                  "orderCode": 99887766,
                  "userId": "d55a541d-f7bb-4b3b-b88e-75c4a4b97fc4",
                  "itemType": "SUBSCRIPTION",
                  "itemId": "BASIC",
                  "amount": 499000,
                  "currency": "VND",
                  "provider": "MOMO"
                }
                """;

        adapter.handlePermanentFailure(payload, new PlanNotFoundException("Missing plan"));

        RecordFailedActivationCommand command = received.get();
        assertThat(command.orderId()).hasToString("f57d6a80-172c-4c54-a3f7-e7756ac0dacf");
        assertThat(command.itemType()).isEqualTo("SUBSCRIPTION");
        assertThat(command.paymentProvider()).isEqualTo("MOMO");
        assertThat(command.errorCode()).isEqualTo("PLAN_NOT_FOUND");
        assertThat(command.rawPayload()).isEqualTo(payload);
    }

    @Test
    void passes_unparseable_payload_for_auditing_without_fabricating_order_data() {
        AtomicReference<RecordFailedActivationCommand> received = new AtomicReference<>();
        SubscriptionCompensationAdapter adapter =
                new SubscriptionCompensationAdapter(received::set, new ObjectMapper());

        adapter.handlePermanentFailure("{bad json", new IllegalArgumentException("Invalid event"));

        assertThat(received.get().orderId()).isNull();
        assertThat(received.get().errorCode()).isEqualTo("INVALID_PAYMENT_EVENT");
        assertThat(received.get().rawPayload()).isEqualTo("{bad json");
    }
}
