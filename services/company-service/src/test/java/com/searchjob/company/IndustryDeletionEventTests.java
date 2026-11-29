package com.searchjob.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.out.messaging.CompanyEventOutbox;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IndustryDeletionEventTests {
    @Test void writesDeletionEventWithNumericIndustryId() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var mapper = new ObjectMapper().findAndRegisterModules();
        var outbox = new CompanyEventOutbox(jdbc, mapper);
        outbox.recordIndustryDeleted(42L);
        var event = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(contains("INSERT INTO company.outbox"), eq("industry"), eq("42"), eq("company.industry_deleted"), event.capture());
        var json = mapper.readTree(event.getValue());
        assertEquals("company.industry_deleted", json.path("event_type").asText());
        assertEquals(42L, json.path("payload").path("industry_id").longValue());
        assertTrue(json.path("payload").path("industry_id").isIntegralNumber());
        assertFalse(json.path("event_id").asText().isBlank());
    }

    @Test void failsDeletionWhenOutboxCannotBeSaved() {
        var jdbc = mock(JdbcTemplate.class);
        doThrow(new IllegalStateException("database unavailable")).when(jdbc)
                .update(anyString(), any(Object[].class));
        var outbox = new CompanyEventOutbox(jdbc, new ObjectMapper());
        assertThrows(IllegalStateException.class, () -> outbox.recordIndustryDeleted(42L));
    }
}
