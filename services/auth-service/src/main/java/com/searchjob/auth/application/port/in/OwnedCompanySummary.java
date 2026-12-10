package com.searchjob.auth.application.port.in;

import java.util.UUID;

/** Lightweight company ownership metadata surfaced to admins when inspecting or locking recruiters. */
public record OwnedCompanySummary(
        UUID id,
        String name,
        String status,
        String verificationStatus
) {
}
