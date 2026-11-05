package com.searchjob.application;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import java.time.Clock;
import java.time.Duration;

@SpringBootApplication
public class ApplicationServiceApplication {
    public static void main(String[] args) { SpringApplication.run(ApplicationServiceApplication.class, args); }
    @Bean Clock clock() { return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1000)); }
}
