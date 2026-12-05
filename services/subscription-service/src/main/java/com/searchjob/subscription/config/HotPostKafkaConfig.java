package com.searchjob.subscription.config;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.*;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class HotPostKafkaConfig {
  @Bean
  public ConcurrentKafkaListenerContainerFactory<String, String> hotPostListenerFactory(
      ConsumerFactory<String, String> consumers, KafkaTemplate<String, String> kafka) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
    factory.setConsumerFactory(consumers);
    factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
    var dlq =
        new DeadLetterPublishingRecoverer(
            kafka, (record, ex) -> new TopicPartition(record.topic() + ".DLQ", record.partition()));
    dlq.setFailIfSendResultIsError(true);
    var errors =
        new DefaultErrorHandler(dlq, new FixedBackOff(1000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    errors.addNotRetryableExceptions(
        IllegalArgumentException.class, com.fasterxml.jackson.core.JsonProcessingException.class);
    factory.setCommonErrorHandler(errors);
    return factory;
  }
}
