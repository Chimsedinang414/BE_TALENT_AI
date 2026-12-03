package com.searchjob.profile.domain.model;

/**
 * Minimal authenticated candidate identity passed from inbound adapters into application use cases.
 */
public record CandidateIdentity(
        String userId,
        String email,
        String displayName,
        String avatarUrl,
        String bearerToken
) {
    public CandidateIdentity(String userId, String email, String displayName) {
        this(userId, email, displayName, null, null);
    }

    public CandidateIdentity(String userId, String email, String displayName, String avatarUrl) {
        this(userId, email, displayName, avatarUrl, null);
    }
}
