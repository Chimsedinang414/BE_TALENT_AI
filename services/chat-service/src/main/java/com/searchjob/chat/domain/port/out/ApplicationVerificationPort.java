package com.searchjob.chat.domain.port.out;

import com.searchjob.chat.domain.model.ApplicationContext;

/**
 * Outbound port to verify recruiter ownership and snapshot metadata of a job application.
 */
public interface ApplicationVerificationPort {

    ApplicationContext verifyForRecruiter(String applicationId, String bearerToken, String correlationId);
}
