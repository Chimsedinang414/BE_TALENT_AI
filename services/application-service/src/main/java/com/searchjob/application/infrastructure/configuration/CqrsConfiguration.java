package com.searchjob.application.infrastructure.configuration;

import com.searchjob.application.infrastructure.search.ElasticsearchProjectionClient;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.*;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Configuration
public class CqrsConfiguration {
    @Bean
    ElasticsearchProjectionClient applicationElasticsearch(ObjectMapper mapper,
            @Value("${application.cqrs.elasticsearch-url:http://localhost:9200}") String url,
            @Value("${application.cqrs.elasticsearch-api-key:}") String apiKey,
            @Value("${application.cqrs.http-timeout:PT5S}") Duration timeout,
            @Value("${application.cqrs.applications-index:searchjob_applications_v1}") String applications,
            @Value("${application.cqrs.history-index:searchjob_application_history_v1}") String history) {
        return new ElasticsearchProjectionClient(mapper, url, apiKey, timeout, applications, history);
    }

    @Bean
    ConcurrentKafkaListenerContainerFactory<String, String> applicationCdcListenerFactory(ConsumerFactory<?, ?> defaults) {
        var properties = new HashMap<>(defaults.getConfigurationProperties());
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 20);
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(properties));
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        // A poison event blocks its partition until repaired/replayed. Never silently skip a row.
        var errors = new DefaultErrorHandler(new FixedBackOff(2000L, FixedBackOff.UNLIMITED_ATTEMPTS));
        // Override the framework's default fatal/skip classifications as well.
        errors.setClassifications(Map.of(Exception.class, true), true);
        factory.setCommonErrorHandler(errors);
        return factory;
    }
}
