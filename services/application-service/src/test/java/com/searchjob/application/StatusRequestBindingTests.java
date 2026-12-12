package com.searchjob.application;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.interfaceadapter.controller.rest.dto.Requests;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StatusRequestBindingTests {
    final JsonMapper mapper = JsonMapper.builder().build();

    @Test void ordinaryStatusRequestDoesNotRequireOptionalDirectHireFields() {
        var request = mapper.readValue("""
            {"status":"offered","version":3,"note":"Offer after a passed interview"}
            """, Requests.UpdateStatus.class);
        assertEquals(ApplicationStatus.offered, request.toCommand().status());
        assertFalse(request.toCommand().directHireConfirmed());
    }
    @Test void explicitDirectHireConfirmationAndReasonArePreserved() {
        var request = mapper.readValue("""
            {"status":"offered","version":3,"note":"Offer","directHireConfirmed":true,"directHireReason":"External interview"}
            """, Requests.UpdateStatus.class);
        assertTrue(request.toCommand().directHireConfirmed());
        assertEquals("External interview", request.toCommand().directHireReason());
    }
    @Test void nullAndFalseConfirmationBothUseTheOrdinaryWorkflow() {
        for (var confirmation : new String[]{"null", "false"}) {
            var request = mapper.readValue("{\"status\":\"offered\",\"version\":3,\"note\":\"Offer\",\"directHireConfirmed\":" + confirmation + "}", Requests.UpdateStatus.class);
            assertFalse(request.toCommand().directHireConfirmed());
        }
    }
    @Test void existingStatusUpdatesKeepWorkingWithoutWaiverFields() {
        for (var status : ApplicationStatus.values()) {
            var request = mapper.readValue("{\"status\":\"" + status.name() + "\",\"version\":3,\"note\":\"Review\"}", Requests.UpdateStatus.class);
            assertEquals(status, request.toCommand().status());
            assertFalse(request.toCommand().directHireConfirmed());
        }
    }
}
