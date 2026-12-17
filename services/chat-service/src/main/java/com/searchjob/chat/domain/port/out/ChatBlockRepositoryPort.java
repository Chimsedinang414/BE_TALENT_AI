package com.searchjob.chat.domain.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

/**
 * Outbound persistence port for candidate-initiated recruiter blocks.
 */
public interface ChatBlockRepositoryPort {

    void block(String candidateId, String companyId, String recruiterId, Instant now);

    void unblock(String candidateId, String companyId);

    boolean isBlocked(String candidateId, String companyId);

    /**
     * Batch lookup to avoid N+1 queries when rendering a candidate or recruiter inbox page.
     *
     * @return set of {@code candidateId:companyId} block keys that are currently active
     */
    Set<String> findBlockedPairs(String userId, Collection<String> partnerIds);

    static String pairKey(String candidateId, String companyId) {
        return candidateId + ":company:" + companyId;
    }
}
