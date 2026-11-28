package com.searchjob.payment.adapter.out.messaging;

import com.searchjob.payment.application.port.out.PaymentEventPublisherPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

/** Outbound Kafka publisher adapter implementing {@link PaymentEventPublisherPort}. */
@Component
public class KafkaPaymentEventPublisherAdapter implements PaymentEventPublisherPort {

    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider;
    private final String paymentTopic;
    private final String paymentDlqTopic;

    public KafkaPaymentEventPublisherAdapter(
            ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider,
            @Value("${payment.kafka.topic:searchjob.payment.events}") String paymentTopic) {
        this(kafkaTemplateProvider, paymentTopic, paymentTopic + ".DLQ");
    }

    @Autowired
    public KafkaPaymentEventPublisherAdapter(
            ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider,
            @Value("${payment.kafka.topic:searchjob.payment.events}") String paymentTopic,
            @Value("${payment.kafka.dlq-topic:searchjob.payment.events.DLQ}") String paymentDlqTopic) {
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.paymentTopic = paymentTopic;
        this.paymentDlqTopic = paymentDlqTopic;
    }

    @Override
    public CompletableFuture<Void> publish(String aggregateId, String payload) {
        return sendToTopic(paymentTopic, aggregateId, payload);
    }

    @Override
    public CompletableFuture<Void> publishDlq(String aggregateId, String payload) {
        return sendToTopic(paymentDlqTopic, aggregateId, payload);
    }

    private CompletableFuture<Void> sendToTopic(String topic, String aggregateId, String payload) {
        KafkaTemplate<String, String> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        if (kafkaTemplate == null) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("KafkaTemplate bean is not available"));
        }
        var future = kafkaTemplate.send(topic, aggregateId, payload);
        return future != null ? future.thenApply(ignored -> null) : null;
    }
}
