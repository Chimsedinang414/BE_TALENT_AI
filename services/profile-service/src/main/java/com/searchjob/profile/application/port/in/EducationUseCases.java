package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.Education;

import java.util.List;

/** Inbound port for managing candidate education history. */
public interface EducationUseCases {

    List<Education> getEducation(String userId);

    Education addEducation(String userId, SaveEducationCommand command);

    Education updateEducation(String userId, String educationId, SaveEducationCommand command);

    void deleteEducation(String userId, String educationId);
}
