package com.searchjob.application.application.model;

import com.searchjob.application.domain.ApplicationStatus;
import java.util.UUID;

public final class Commands {
    private Commands() {}
    public record Submit(UUID jobId, UUID resumeId, String coverLetter) {}
    public record Withdraw(Long version, String reason) {}
    public record UpdateStatus(ApplicationStatus status, Long version, String note) {}
}
