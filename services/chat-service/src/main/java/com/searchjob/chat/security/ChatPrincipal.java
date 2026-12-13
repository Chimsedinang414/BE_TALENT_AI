package com.searchjob.chat.security;

import java.util.Set;

/**
 * Authenticated user principal extracted from verified JWT claims.
 */
public record ChatPrincipal(
        String userId,
        Set<String> roles
) {
    public boolean isRecruiter() {
        return roles.contains("ROLE_RECRUITER");
    }

    public boolean isCandidate() {
        return roles.contains("ROLE_CANDIDATE");
    }
}
