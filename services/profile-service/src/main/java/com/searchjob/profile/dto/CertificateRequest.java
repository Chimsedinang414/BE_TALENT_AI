package com.searchjob.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CertificateRequest(@NotBlank @Size(max = 200) String name,
        @Size(max = 200) String issuer, @Size(max = 200) String credentialId,
        @Size(max = 1000) String credentialUrl, Instant issuedAt, Instant expiresAt) {}
