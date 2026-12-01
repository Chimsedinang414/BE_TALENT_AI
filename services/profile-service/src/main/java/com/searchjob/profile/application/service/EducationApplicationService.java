package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.EducationUseCases;
import com.searchjob.profile.application.port.in.SaveEducationCommand;
import com.searchjob.profile.application.port.out.EducationPersistencePort;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.Education;

import java.util.List;

/**
 * Pure Java application service managing candidate education history.
 */
public class EducationApplicationService implements EducationUseCases {

    private final EducationPersistencePort educationPort;

    public EducationApplicationService(EducationPersistencePort educationPort) {
        this.educationPort = educationPort;
    }

    @Override
    public List<Education> getEducation(String userId) {
        return educationPort.findAllByUserIdOrderByStartDateDesc(userId);
    }

    @Override
    public Education addEducation(String userId, SaveEducationCommand command) {
        Education education = Education.create(
                userId,
                command.school(),
                command.degree(),
                command.fieldOfStudy(),
                command.description(),
                command.startDate(),
                command.endDate(),
                command.isStudying()
        );
        return educationPort.save(education);
    }

    @Override
    public Education updateEducation(String userId, String educationId, SaveEducationCommand command) {
        Education existing = educationPort.findByUserIdAndId(userId, educationId)
                .orElseThrow(() -> new ResourceNotFoundException("Education not found"));
        existing.update(
                command.school(),
                command.degree(),
                command.fieldOfStudy(),
                command.description(),
                command.startDate(),
                command.endDate(),
                command.isStudying()
        );
        return educationPort.save(existing);
    }

    @Override
    public void deleteEducation(String userId, String educationId) {
        Education existing = educationPort.findByUserIdAndId(userId, educationId)
                .orElseThrow(() -> new ResourceNotFoundException("Education not found"));
        educationPort.delete(existing);
    }
}
