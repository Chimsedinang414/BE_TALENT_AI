package com.searchjob.application.domain;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class JobApplicationTests {
    private final Instant now = Instant.parse("2026-11-27T00:00:00Z");

    private JobApplication application(ApplicationStatus status) {
        var app = new JobApplication();
        app.setStatus(status); app.setVersion(3L);
        return app;
    }

    @Test void transitionsFollowTheRecruitmentWorkflow() {
        var app = application(ApplicationStatus.submitted);
        for (var next : new ApplicationStatus[]{ApplicationStatus.reviewing, ApplicationStatus.shortlisted,
                ApplicationStatus.interview_scheduled, ApplicationStatus.offered, ApplicationStatus.hired}) {
            app.transitionTo(next, 3L, now);
            assertEquals(next, app.getStatus());
            assertEquals(now, app.getUpdatedAt());
        }
        assertEquals("INVALID_TRANSITION", assertThrows(ApplicationException.class,
                () -> app.transitionTo(ApplicationStatus.rejected, 3L, now)).code());
    }

    @Test void staleVersionAndSkippedStepsDoNotMutateTheApplication() {
        var app = application(ApplicationStatus.submitted);
        assertEquals("STALE_VERSION", assertThrows(ApplicationException.class,
                () -> app.transitionTo(ApplicationStatus.reviewing, 2L, now)).code());
        assertEquals("INVALID_TRANSITION", assertThrows(ApplicationException.class,
                () -> app.transitionTo(ApplicationStatus.hired, 3L, now)).code());
        assertEquals(ApplicationStatus.submitted, app.getStatus());
        assertNull(app.getUpdatedAt());
    }

    @Test void withdrawalPreservesVersionChecksAndTerminalStateRules() {
        var app = application(ApplicationStatus.reviewing);
        assertEquals("STALE_VERSION", assertThrows(ApplicationException.class, () -> app.withdraw(2L, now)).code());
        app.withdraw(3L, now);
        assertEquals(ApplicationStatus.withdrawn, app.getStatus());
        for (var terminal : new ApplicationStatus[]{ApplicationStatus.rejected, ApplicationStatus.hired}) {
            assertEquals("INVALID_TRANSITION", assertThrows(ApplicationException.class,
                    () -> application(terminal).withdraw(3L, now)).code());
        }
    }
}
