package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.Experience;

import java.util.List;

/** Inbound port for managing candidate work experience history. */
public interface ExperienceUseCases {

    List<Experience> getExperience(String userId);

    Experience addExperience(String userId, SaveExperienceCommand command);

    Experience updateExperience(String userId, String experienceId, SaveExperienceCommand command);

    void deleteExperience(String userId, String experienceId);
}
