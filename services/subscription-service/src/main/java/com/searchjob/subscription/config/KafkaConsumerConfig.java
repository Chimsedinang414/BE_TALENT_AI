package com.searchjob.subscription.config;

import com.searchjob.subscription.adapter.in.messaging.SubscriptionCompensationAdapter;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

@EnableKafka
@Configuration
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String bootstrapServers;

    @Value("${spring.kafka.consumer.group-id:subscription-service-group}")
    private String groupId;

    @Value("${subscription.kafka.payment-dlq-topic:searchjob.payment.events.DLQ}")
    private String paymentDlqTopic;

    @Bean
    public ConsumerFactory<String, String> consumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new DefaultKafkaConsumerFactory<>(props);
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider,
            ObjectProvider<SubscriptionCompensationAdapter> compensationServiceProvider) {

        KafkaTemplate<String, String> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        DeadLetterPublishingRecoverer dlqRecoverer = kafkaTemplate != null
                ? new DeadLetterPublishingRecoverer(
                        kafkaTemplate,
                        (record, ex) -> new TopicPartition(paymentDlqTopic, record.partition()))
                : null;

        ConsumerRecordRecoverer combinedRecoverer = (ConsumerRecord<?, ?> record, Exception exception) -> {
            String rawPayload = record.value() != null ? record.value().toString() : "";
            log.error("Exhausted retries for payment event on topic {} partition {} offset {}. Routing to DLQ & compensation.",
                    record.topic(), record.partition(), record.offset(), exception);

            SubscriptionCompensationAdapter compensationService = compensationServiceProvider.getIfAvailable();
            if (compensationService != null) {
                try {
                    compensationService.handlePermanentFailure(rawPayload, exception);
                } catch (Exception compEx) {
                    log.error("Failed to persist compensation record for DLQ payload", compEx);
                }
            }

            if (dlqRecoverer != null) {
                try {
                    dlqRecoverer.accept(record, exception);
                } catch (Exception dlqEx) {
                    log.error("Failed to publish record to DLQ topic {}", paymentDlqTopic, dlqEx);
                }
            }
        };

        DefaultErrorHandler handler = new DefaultErrorHandler(combinedRecoverer, new FixedBackOff(1000L, 3));
        handler.addNotRetryableExceptions(PlanNotFoundException.class, IllegalArgumentException.class);
        return handler;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            DefaultErrorHandler kafkaErrorHandler) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory());
        factory.setCommonErrorHandler(kafkaErrorHandler);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        return factory;
    }
}

