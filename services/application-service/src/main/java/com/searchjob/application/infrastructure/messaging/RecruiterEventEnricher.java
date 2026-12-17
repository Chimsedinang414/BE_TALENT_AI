package com.searchjob.application.infrastructure.messaging;

import com.searchjob.application.usecase.gateway.JobGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.UUID;

/** Withdrawals and older submissions have no job creator in the stored event.
 * Resolve them after commit. A failed lookup must not block the original Kafka event. */
@Component
public class RecruiterEventEnricher {
    private static final Logger log = LoggerFactory.getLogger(RecruiterEventEnricher.class);
    private final JobGateway jobs;
    private final ObjectMapper mapper;

    public RecruiterEventEnricher(JobGateway jobs, ObjectMapper mapper) {
        this.jobs = jobs;
        this.mapper = mapper;
    }

    public String enrich(String original) {
        if (!original.contains("application.withdrawn") && !original.contains("application.created")) return original;
        try {
            var event = mapper.readTree(original);
            String type = event.path("event_type").asString("");
            if (!type.equals("application.withdrawn") && !type.equals("application.created")) return original;
            if (!(event.get("payload") instanceof ObjectNode payload)
                    || !payload.path("recruiter_id").asString("").isBlank()) return original;
            String jobId = payload.path("job_id").asString("");
            var status = jobs.status(UUID.fromString(jobId));
            if (!jobId.equals(status.jobId()) || !payload.path("company_id").asString("").equals(status.companyId())
                    || status.recruiterId() == null || status.recruiterId().isBlank()) return original;
            payload.put("recruiter_id", status.recruiterId());
            return mapper.writeValueAsString(event);
        } catch (RuntimeException unavailable) {
            log.warn("Recruiter lookup skipped, publishing original application event: {}", unavailable.getClass().getSimpleName());
            return original;
        }
    }
}
