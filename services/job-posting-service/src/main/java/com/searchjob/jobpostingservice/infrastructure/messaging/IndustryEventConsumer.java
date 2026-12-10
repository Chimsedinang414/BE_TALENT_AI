package com.searchjob.jobpostingservice.infrastructure.messaging;

import com.searchjob.jobpostingservice.application.service.JobCategoryService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class IndustryEventConsumer {
    private final ObjectMapper mapper;
    private final JobCategoryService categories;

    public IndustryEventConsumer(ObjectMapper mapper, JobCategoryService categories) {
        this.mapper = mapper;
        this.categories = categories;
    }

    @KafkaListener(
            topics = "${jobs.company-events-topic}",
            groupId = "${jobs.industry-events-consumer-group:${spring.kafka.consumer.group-id:job-posting-industry-events}}")
    public void consume(String message) {
        var event = mapper.readTree(message);
        if (!"company.industry_deleted".equals(event.path("event_type").asText())) return;
        var id = event.path("payload").path("industry_id");
        if (!id.isIntegralNumber() || !id.canConvertToLong() || id.asLong() <= 0) {
            throw new IllegalArgumentException("industry_deleted event requires a positive industry_id");
        }
        categories.detachDeletedIndustry(id.asLong());
    }
}
