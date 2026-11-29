package com.searchjob.jobpostingservice.infrastructure.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class IndustryKafkaConfig {
    @Bean
    DefaultErrorHandler industryEventErrorHandler() {
        // Never acknowledge and discard a deletion merely because the database is temporarily unavailable.
        return new DefaultErrorHandler(new FixedBackOff(1000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
