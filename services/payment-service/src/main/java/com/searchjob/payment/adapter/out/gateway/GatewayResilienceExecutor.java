package com.searchjob.payment.adapter.out.gateway;

import com.searchjob.payment.domain.exception.PaymentGatewayException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Lightweight resilience guard (exponential-backoff retry + stateful circuit breaker)
 * around outbound HTTP calls to external payment providers.
 */
@Component
public class GatewayResilienceExecutor {

    private static final Logger log = LoggerFactory.getLogger(GatewayResilienceExecutor.class);

    public enum CircuitState {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int maxAttempts;
    private final long baseBackoffMs;
    private final int failureThreshold;
    private final Duration openDuration;
    private final ConcurrentHashMap<String, ProviderCircuit> circuits = new ConcurrentHashMap<>();

    public GatewayResilienceExecutor() {
        this(3, 200L, 5, Duration.ofSeconds(30));
    }

    @Autowired
    public GatewayResilienceExecutor(
            @Value("${payment.gateway.retry.max-attempts:3}") int maxAttempts,
            @Value("${payment.gateway.retry.backoff-ms:200}") long baseBackoffMs,
            @Value("${payment.gateway.circuit-breaker.failure-threshold:5}") int failureThreshold,
            @Value("${payment.gateway.circuit-breaker.open-duration-seconds:30}") long openDurationSeconds) {
        this(maxAttempts, baseBackoffMs, failureThreshold, Duration.ofSeconds(Math.max(1, openDurationSeconds)));
    }

    public GatewayResilienceExecutor(
            int maxAttempts,
            long baseBackoffMs,
            int failureThreshold,
            Duration openDuration) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.baseBackoffMs = Math.max(0L, baseBackoffMs);
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDuration = openDuration != null ? openDuration : Duration.ofSeconds(30);
    }

    /** Executes a provider HTTP operation guarded by retry and per-provider circuit breaker. */
    public <T> T execute(String provider, String operation, Supplier<T> action) {
        ProviderCircuit circuit = circuits.computeIfAbsent(provider, ignored -> new ProviderCircuit());
        circuit.assertCallPermitted(provider, openDuration);

        RuntimeException lastException = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                T result = action.get();
                circuit.onSuccess(provider);
                return result;
            } catch (RuntimeException ex) {
                lastException = ex;
                if (!isTransientFailure(ex)) {
                    // Provider business error (e.g. 4xx or invalid order params): do not trip circuit or retry.
                    circuit.onSuccess(provider);
                    throw ex;
                }
                if (attempt < maxAttempts) {
                    log.warn("[GatewayResilience] {} {} transient failure (attempt {}/{}): {}",
                            provider, operation, attempt, maxAttempts, ex.getMessage());
                    sleepBackoff(attempt);
                }
            }
        }

        circuit.onTransientFailure(provider, failureThreshold, openDuration);
        throw lastException;
    }

    public CircuitState getCircuitState(String provider) {
        ProviderCircuit circuit = circuits.get(provider);
        return circuit != null ? circuit.getStateSnapshot() : CircuitState.CLOSED;
    }

    static boolean isTransientFailure(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ResourceAccessException) {
                return true;
            }
            if (current instanceof RestClientResponseException httpEx) {
                return httpEx.getStatusCode().is5xxServerError();
            }
            current = current.getCause();
        }
        return false;
    }

    private void sleepBackoff(int attempt) {
        if (baseBackoffMs <= 0L) {
            return;
        }
        long delayMs = baseBackoffMs * (1L << Math.min(4, attempt - 1));
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class ProviderCircuit {
        private CircuitState state = CircuitState.CLOSED;
        private int consecutiveFailures = 0;
        private Instant openedUntil = Instant.EPOCH;
        private boolean halfOpenProbeInFlight = false;

        synchronized void assertCallPermitted(String provider, Duration openDuration) {
            Instant now = Instant.now();
            if (state == CircuitState.OPEN) {
                if (now.isBefore(openedUntil)) {
                    throw new PaymentGatewayException(
                            "Cổng thanh toán " + provider + " đang tạm gián đoạn (Circuit Breaker OPEN)");
                }
                state = CircuitState.HALF_OPEN;
                halfOpenProbeInFlight = true;
                log.info("[GatewayResilience] {} circuit transitioning OPEN -> HALF_OPEN", provider);
                return;
            }
            if (state == CircuitState.HALF_OPEN) {
                if (halfOpenProbeInFlight) {
                    throw new PaymentGatewayException(
                            "Cổng thanh toán " + provider + " đang kiểm tra khôi phục (HALF_OPEN)");
                }
                halfOpenProbeInFlight = true;
            }
        }

        synchronized void onSuccess(String provider) {
            if (state != CircuitState.CLOSED) {
                log.info("[GatewayResilience] {} circuit recovered -> CLOSED", provider);
            }
            state = CircuitState.CLOSED;
            consecutiveFailures = 0;
            halfOpenProbeInFlight = false;
        }

        synchronized void onTransientFailure(String provider, int failureThreshold, Duration openDuration) {
            halfOpenProbeInFlight = false;
            consecutiveFailures++;
            if (state == CircuitState.HALF_OPEN || consecutiveFailures >= failureThreshold) {
                state = CircuitState.OPEN;
                openedUntil = Instant.now().plus(openDuration);
                log.error("[GatewayResilience] {} circuit TRIPPED -> OPEN until {} after {} transient failures",
                        provider, openedUntil, consecutiveFailures);
            }
        }

        synchronized CircuitState getStateSnapshot() {
            return state;
        }
    }
}
