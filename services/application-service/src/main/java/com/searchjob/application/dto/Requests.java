package com.searchjob.application.dto;

import com.searchjob.application.entity.ApplicationStatus;
import jakarta.validation.constraints.*;
import java.util.UUID;

public final class Requests {
    private Requests() {}
    public record Submit(@NotNull UUID jobId, @NotNull UUID resumeId, @Size(max = 10000) String coverLetter) {}
    public record Withdraw(@NotNull @PositiveOrZero Long version, @Size(max = 2000) String reason) {}
    public record UpdateStatus(@NotNull ApplicationStatus status, @NotNull @PositiveOrZero Long version,
                               @Size(max = 2000) String note) {}
}
