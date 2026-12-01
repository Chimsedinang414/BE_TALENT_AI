package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.Profile;

import java.util.List;

/** Inbound port for candidate profile, avatar, and skills use cases. */
public interface ProfileUseCases {

    Profile getOrCreateProfile(CandidateIdentity candidate);

    Profile updateProfile(CandidateIdentity candidate, UpdateProfileCommand command);

    Profile uploadAvatar(CandidateIdentity candidate, FilePayload file);

    Profile deleteAvatar(CandidateIdentity candidate);

    List<String> getSkills(CandidateIdentity candidate);

    Profile setSkills(CandidateIdentity candidate, List<String> skills);
}
