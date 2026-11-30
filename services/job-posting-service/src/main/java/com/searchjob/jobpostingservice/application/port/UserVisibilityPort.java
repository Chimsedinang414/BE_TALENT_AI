package com.searchjob.jobpostingservice.application.port;

import java.util.UUID;

/** Port for checking and updating local user lock state synchronized from auth-service. */
public interface UserVisibilityPort {

    default boolean isLocked(UUID userId) {
        return false;
    }

    default void setLocked(UUID userId, boolean locked) {}
}
