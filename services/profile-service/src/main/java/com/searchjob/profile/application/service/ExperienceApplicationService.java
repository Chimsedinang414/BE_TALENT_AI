package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.ExperienceUseCases;
import com.searchjob.profile.application.port.in.SaveExperienceCommand;
import com.searchjob.profile.application.port.out.ExperiencePersistencePort;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.Experience;

import java.util.List;

/**
 * Pure Java application service managing candidate work experience history.
 */
public class ExperienceApplicationService implements ExperienceUseCases {

    private final ExperiencePersistencePort experiencePort;

    public ExperienceApplicationService(ExperiencePersistencePort experiencePort) {
        this.experiencePort = experiencePort;
    }

    @Override
    public List<Experience> getExperience(String userId) {
        return experiencePort.findAllByUserIdOrderByStartDateDesc(userId);
    }

    @Override
    public Experience addExperience(String userId, SaveExperienceCommand command) {
        Experience experience = Experience.create(
                userId,
                command.company(),
                command.title(),
                command.location(),
                command.description(),
                command.startDate(),
                command.endDate(),
                command.current()
        );
        return experiencePort.save(experience);
    }

    @Override
    public Experience updateExperience(String userId, String experienceId, SaveExperienceCommand command) {
        Experience existing = experiencePort.findByUserIdAndId(userId, experienceId)
                .orElseThrow(() -> new ResourceNotFoundException("Experience not found"));
        existing.update(
                command.company(),
                command.title(),
                command.location(),
                command.description(),
                command.startDate(),
                command.endDate(),
                command.current()
        );
        return experiencePort.save(existing);
    }

    @Override
    public void deleteExperience(String userId, String experienceId) {
        Experience existing = experiencePort.findByUserIdAndId(userId, experienceId)
                .orElseThrow(() -> new ResourceNotFoundException("Experience not found"));
        experiencePort.delete(existing);
    }
}
