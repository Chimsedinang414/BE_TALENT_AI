package com.searchjob.application.infrastructure.messaging;

import com.searchjob.application.infrastructure.messaging.ApplicationOutboxPublisher.OutboxEnqueuedEvent;
import com.searchjob.application.infrastructure.messaging.ApplicationOutboxPublisher.RetryPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.sql.ResultSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApplicationOutboxPublisherTests {

    private static final String TOPIC = "searchjob.application.events";

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private KafkaTemplate<String, String> kafka;

    @Mock
    private ScheduledExecutorService scheduler;

    private ApplicationOutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        var enricher = new RecruiterEventEnricher(mock(com.searchjob.application.usecase.gateway.JobGateway.class),
                new tools.jackson.databind.ObjectMapper());
        publisher = new ApplicationOutboxPublisher(jdbc, kafka, TOPIC, new RetryPolicy(2_000L, 10_000L, 3), scheduler, enricher);
    }

    @Test
    void should_scheduleFastRetryWithExponentialBackoffAndStopAtMaxAttempts_when_kafkaFails() {
        stubPendingRow(1L, "app-1", "{\"event_id\":\"evt-1\"}", "evt-1");
        when(kafka.send(eq(TOPIC), eq("app-1"), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        ArgumentCaptor<Runnable> retryTask = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);

        // Attempt 1 -> schedules 2s
        publisher.publishPending();
        verify(scheduler, times(1)).schedule(retryTask.capture(), delayCaptor.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delayCaptor.getValue()).isEqualTo(2_000L);

        // Attempt 2 -> schedules 4s
        retryTask.getValue().run();
        verify(scheduler, times(2)).schedule(retryTask.capture(), delayCaptor.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delayCaptor.getValue()).isEqualTo(4_000L);

        // Attempt 3 -> schedules 8s
        retryTask.getValue().run();
        verify(scheduler, times(3)).schedule(retryTask.capture(), delayCaptor.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delayCaptor.getValue()).isEqualTo(8_000L);

        // Attempt 4 exceeds maxAttempts (3) -> stops fast retry, falls back to scheduled poll
        retryTask.getValue().run();
        verify(scheduler, times(3)).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
        verify(jdbc, times(4)).update(
                eq("UPDATE application.outbox SET retry_count = retry_count + 1 WHERE id = ?"), eq(1L));
    }

    @Test
    void should_resetBackoffAndMarkPublished_when_retrySucceeds() {
        stubPendingRow(2L, "app-2", "{\"event_id\":\"evt-2\"}", "evt-2");
        CompletableFuture<SendResult<String, String>> ok = CompletableFuture.completedFuture(null);
        when(kafka.send(eq(TOPIC), eq("app-2"), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("transient")))
                .thenReturn(ok)
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("transient again")));

        ArgumentCaptor<Runnable> retryTask = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Long> delayCaptor = ArgumentCaptor.forClass(Long.class);

        // First failure -> schedules 2s
        publisher.publishPending();
        verify(scheduler, times(1)).schedule(retryTask.capture(), delayCaptor.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delayCaptor.getValue()).isEqualTo(2_000L);

        // Retry succeeds -> marks published and resets failure counter
        retryTask.getValue().run();
        verify(jdbc, times(1)).update(
                eq("UPDATE application.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL"), eq(2L));

        // Next failure should start again from initial delay (2s), not 4s
        publisher.publishPending();
        verify(scheduler, times(2)).schedule(any(Runnable.class), delayCaptor.capture(), eq(TimeUnit.MILLISECONDS));
        assertThat(delayCaptor.getValue()).isEqualTo(2_000L);
    }

    @Test
    void should_triggerImmediateRelay_when_outboxEnqueued() {
        stubPendingRow(3L, "app-3", "{\"event_id\":\"evt-3\"}", "evt-3");
        when(kafka.send(eq(TOPIC), eq("app-3"), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        ArgumentCaptor<Runnable> immediateTask = ArgumentCaptor.forClass(Runnable.class);
        publisher.onOutboxEnqueued(new OutboxEnqueuedEvent());

        verify(scheduler).execute(immediateTask.capture());
        immediateTask.getValue().run();

        verify(jdbc).update(
                eq("UPDATE application.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL"), eq(3L));
        verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any(TimeUnit.class));
    }

    @SuppressWarnings("unchecked")
    private void stubPendingRow(long id, String aggregateId, String payload, String eventId) {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(50))).thenAnswer(invocation -> {
            RowMapper<Object> mapper = invocation.getArgument(1);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getLong("id")).thenReturn(id);
            when(rs.getString("aggregate_id")).thenReturn(aggregateId);
            when(rs.getString("payload")).thenReturn(payload);
            when(rs.getString("event_id")).thenReturn(eventId);
            return List.of(mapper.mapRow(rs, 0));
        });
    }
}
