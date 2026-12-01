package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.infrastructure.messaging.IndustryEventConsumer;
import com.searchjob.jobpostingservice.application.service.JobCategoryService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IndustryEventConsumerTests {
    private final JobCategoryService categories = mock(JobCategoryService.class);
    private final IndustryEventConsumer consumer = new IndustryEventConsumer(new ObjectMapper(), categories);

    @Test void routesOnlyIndustryDeletions() {
        consumer.consume("{\"event_type\":\"company.verification_updated\",\"payload\":{}}");
        verifyNoInteractions(categories);
        consumer.consume("{\"event_type\":\"company.industry_deleted\",\"payload\":{\"industry_id\":42}}");
        verify(categories).detachDeletedIndustry(42L);
    }

    @Test void rejectsMalformedDeletionIdsInsteadOfDetachingWrongParent() {
        for (String id : new String[]{"null", "0", "-1", "1.5", "\"42\"", "9223372036854775808"}) {
            assertThrows(IllegalArgumentException.class, () -> consumer.consume(
                    "{\"event_type\":\"company.industry_deleted\",\"payload\":{\"industry_id\":" + id + "}}"));
        }
        verifyNoInteractions(categories);
    }

    @Test void propagatesDatabaseFailuresForKafkaRetry() {
        doThrow(new IllegalStateException("database unavailable")).when(categories).detachDeletedIndustry(42L);
        assertThrows(IllegalStateException.class, () -> consumer.consume(
                "{\"event_type\":\"company.industry_deleted\",\"payload\":{\"industry_id\":42}}"));
    }
}
