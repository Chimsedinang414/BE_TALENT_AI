package com.searchjob.auth.application.port.out;

/**
 * Outbound port tracking failed login attempts and temporary brute-force lockouts
 * across account and client IP scopes.
 */
public interface LoginAttemptPort {

    boolean isLocked(String email, String clientIp);

    void recordFailedAttempt(String email, String clientIp);

    void clearFailedAttempts(String email, String clientIp);

    default boolean isLocked(String email) {
        return isLocked(email, null);
    }

    default void recordFailedAttempt(String email) {
        recordFailedAttempt(email, null);
    }

    default void clearFailedAttempts(String email) {
        clearFailedAttempts(email, null);
    }
}
