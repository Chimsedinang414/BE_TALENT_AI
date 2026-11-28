package com.searchjob.auth.application.port.out;

/**
 * Outbound port tracking failed login attempts and temporary brute-force lockouts by email.
 */
public interface LoginAttemptPort {

    boolean isLocked(String email);

    void recordFailedAttempt(String email);

    void clearFailedAttempts(String email);
}
