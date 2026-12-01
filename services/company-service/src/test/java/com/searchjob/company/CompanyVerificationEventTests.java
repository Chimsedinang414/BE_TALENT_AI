package com.searchjob.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.VerificationStatus;
import com.searchjob.company.adapter.out.messaging.CompanyEventOutbox;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CompanyVerificationEventTests {
    @Test void writesAggregateTypeRequiredByTheActualOutboxSchema() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var mapper = new ObjectMapper().findAndRegisterModules();
        var company = new Company();
        company.setId(UUID.randomUUID());
        company.setUserId(UUID.randomUUID());
        company.setName("Integration fixture");
        company.setVerificationStatus(VerificationStatus.REJECTED);
        var event = ArgumentCaptor.forClass(String.class);
        new CompanyEventOutbox(jdbc, mapper).recordVerification(company);
        verify(jdbc).update(contains("aggregate_type"), eq("company"), eq(company.getId().toString()), eq("company.verification_updated"), event.capture());
        var payload = mapper.readTree(event.getValue()).path("payload");
        assertEquals(company.getId().toString(), payload.path("company_id").asText());
        assertEquals("REJECTED", payload.path("verification_status").asText());
    }
}
