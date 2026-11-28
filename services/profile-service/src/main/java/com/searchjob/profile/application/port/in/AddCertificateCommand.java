package com.searchjob.profile.application.port.in;

import java.time.Instant;

/** Input command for adding a candidate certificate. */
public record AddCertificateCommand(
        String name,
        String issuer,
        String credentialId,
        String credentialUrl,
        Instant issuedAt,
        Instant expiresAt
) {}
