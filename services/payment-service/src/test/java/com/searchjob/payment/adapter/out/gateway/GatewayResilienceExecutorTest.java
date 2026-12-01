package com.searchjob.payment.adapter.out.gateway;

import com.searchjob.payment.domain.exception.PaymentGatewayException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayResilienceExecutorTest {

    @Test
    @DisplayName("should retry transient network failures and succeed once provider recovers")
    void should_retry_transient_failures_and_succeed() {
        GatewayResilienceExecutor executor = new GatewayResilienceExecutor(3, 1L, 5, Duration.ofSeconds(30));
        AtomicInteger attempts = new AtomicInteger();

        String result = executor.execute("MOMO", "create", () -> {
            if (attempts.incrementAndGet() < 3) {
                throw new ResourceAccessException("Read timed out");
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(attempts.get()).isEqualTo(3);
        assertThat(executor.getCircuitState("MOMO")).isEqualTo(GatewayResilienceExecutor.CircuitState.CLOSED);
    }

    @Test
    @DisplayName("should open circuit breaker after repeated transient failures and fail fast without retrying")
    void should_open_circuit_after_repeated_failures_and_recover_after_timeout() throws InterruptedException {
        GatewayResilienceExecutor executor = new GatewayResilienceExecutor(2, 0L, 2, Duration.ofMillis(40));
        AtomicInteger calls = new AtomicInteger();

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> executor.execute("ZALOPAY", "create", () -> {
                calls.incrementAndGet();
                throw new ResourceAccessException("Connection refused");
            })).isInstanceOf(ResourceAccessException.class);
        }

        assertThat(calls.get()).isEqualTo(4);
        assertThat(executor.getCircuitState("ZALOPAY")).isEqualTo(GatewayResilienceExecutor.CircuitState.OPEN);

        // Circuit OPEN: fails fast without invoking downstream supplier
        assertThatThrownBy(() -> executor.execute("ZALOPAY", "create", () -> {
            calls.incrementAndGet();
            return "should-not-run";
        })).isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("Circuit Breaker OPEN");
        assertThat(calls.get()).isEqualTo(4);

        // After open duration expires, HALF_OPEN probe succeeds and resets circuit to CLOSED
        Thread.sleep(60L);
        String probeResult = executor.execute("ZALOPAY", "create", () -> "recovered");
        assertThat(probeResult).isEqualTo("recovered");
        assertThat(executor.getCircuitState("ZALOPAY")).isEqualTo(GatewayResilienceExecutor.CircuitState.CLOSED);
    }
}
