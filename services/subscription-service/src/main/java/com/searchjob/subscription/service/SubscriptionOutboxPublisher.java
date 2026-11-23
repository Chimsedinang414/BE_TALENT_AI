package com.searchjob.subscription.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class SubscriptionOutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(SubscriptionOutboxPublisher.class);
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;

    public SubscriptionOutboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka,
            @Value("${subscription.kafka.subscription-topic:searchjob.subscription.events}") String topic) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${subscription.outbox.poll-interval-ms:1000}")
    public void publishPending() {
        List<OutboxRow> rows = jdbc.query("""
                SELECT id, aggregate_id, payload::text
                FROM subscription.outbox
                WHERE published_at IS NULL
                ORDER BY id
                LIMIT 50
                """, (rs, rowNum) -> new OutboxRow(rs.getLong("id"), rs.getString("aggregate_id"), rs.getString("payload")));

        for (OutboxRow row : rows) {
            try {
                kafka.send(topic, row.aggregateId(), row.payload()).get();
                jdbc.update("UPDATE subscription.outbox SET published_at = now() WHERE id = ? AND published_at IS NULL", row.id());
            } catch (Exception e) {
                jdbc.update("UPDATE subscription.outbox SET retry_count = retry_count + 1 WHERE id = ?", row.id());
                log.error("Could not publish subscription outbox event {} to {}", row.id(), topic, e);
            }
        }
    }

    private record OutboxRow(long id, String aggregateId, String payload) {}
}
