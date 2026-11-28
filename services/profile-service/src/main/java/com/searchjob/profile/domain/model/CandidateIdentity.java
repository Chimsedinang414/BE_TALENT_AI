package com.searchjob.profile.domain.model;

/**
 * Minimal authenticated candidate identity passed from inbound adapters into application use cases.
 */
public record CandidateIdentity(
        String userId,
        String email,
        String displayName
) {}
