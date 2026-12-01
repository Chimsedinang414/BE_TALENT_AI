package com.searchjob.company;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.out.audit.PersistentAuditLogWriter;
import com.searchjob.company.adapter.out.persistence.entity.AuditLog;
import com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PersistentAuditLogWriterTests {
    @Test
    void propagatesStorageFailureSoCallerCanRollBack() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        IllegalStateException failure = new IllegalStateException("Audit database unavailable");
        when(repository.save(any(AuditLog.class))).thenThrow(failure);
        PersistentAuditLogWriter writer = new PersistentAuditLogWriter(repository, new ObjectMapper());

        assertThatThrownBy(() -> writer.record(UUID.randomUUID(), "ROLE_ADMIN", "SUSPEND", "COMPANY",
                UUID.randomUUID().toString(), "Policy violation", "ACTIVE", "SUSPENDED", null))
                .isInstanceOf(IllegalStateException.class).hasCause(failure);
    }

    @Test
    void propagatesSerializationFailureBeforeWritingIncompleteHistory() throws Exception {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        ObjectMapper mapper = mock(ObjectMapper.class);
        JsonProcessingException failure = new JsonProcessingException("Cannot serialize history") {};
        when(mapper.writeValueAsString(any())).thenThrow(failure);
        PersistentAuditLogWriter writer = new PersistentAuditLogWriter(repository, mapper);

        assertThatThrownBy(() -> writer.record(UUID.randomUUID(), "ROLE_ADMIN", "RESTORE", "COMPANY",
                UUID.randomUUID().toString(), "Issue resolved", Map.of("status", "SUSPENDED"), "ACTIVE", null))
                .isInstanceOf(IllegalStateException.class).hasCause(failure);
        verifyNoInteractions(repository);
    }
}
