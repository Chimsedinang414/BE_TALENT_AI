package com.searchjob.jobpostingservice.infrastructure.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.time.Clock;
import java.time.Duration;

@Configuration
@EnableScheduling
public class TimeConfig {
    @Bean
    // PostgreSQL timestamptz stores microseconds. Use the same precision in Java and SQL boundary checks.
    Clock clock() { return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1000)); }
}
