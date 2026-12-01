package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.Profile;

import java.util.Optional;

/** Outbound persistence port for candidate profiles. */
public interface ProfilePersistencePort {

    Optional<Profile> findByUserId(String userId);

    Profile save(Profile profile);
}
