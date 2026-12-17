package com.searchjob.application.infrastructure.messaging;

import com.searchjob.application.usecase.gateway.JobGateway;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RecruiterEventEnricherTest {
    private final JobGateway jobs = mock(JobGateway.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final RecruiterEventEnricher enricher = new RecruiterEventEnricher(jobs, mapper);
    private final UUID job = UUID.randomUUID();
    private final String withdrawn = """
            {"event_type":"application.withdrawn","event_id":"evt","payload":{"job_id":"%s","company_id":"company"}}
            """.formatted(job);

    @Test void resolvesCreatorForWithdrawalsAndOldSubmissionsEvenWhenClosed() {
        when(jobs.status(job)).thenReturn(new JobGateway.JobStatus(job.toString(), "company", false, "creator"));
        for (String original : new String[]{withdrawn, withdrawn.replace("withdrawn", "created")}) {
            var result = mapper.readTree(enricher.enrich(original));
            assertThat(result.path("payload").path("recruiter_id").asString()).isEqualTo("creator");
            assertThat(result.path("event_id").asString()).isEqualTo("evt");
        }
    }

    @Test void lookupFailuresAndMismatchedCompaniesNeverBlockOrMisrouteEvents() {
        when(jobs.status(job)).thenReturn(new JobGateway.JobStatus(job.toString(), "other", true, "foreign"))
                .thenThrow(new IllegalStateException("service down"));
        assertThat(enricher.enrich(withdrawn)).isEqualTo(withdrawn);
        assertThat(enricher.enrich(withdrawn)).isEqualTo(withdrawn);
    }

    @Test void preservesAlreadyAddressedAndUnrelatedEvents() {
        String addressed = withdrawn.replace("withdrawn", "created").replace("\"company_id\"", "\"recruiter_id\"");
        String changed = withdrawn.replace("withdrawn", "status_changed");
        assertThat(enricher.enrich(addressed)).isEqualTo(addressed);
        assertThat(enricher.enrich(changed)).isEqualTo(changed);
        verifyNoInteractions(jobs);
    }
}
