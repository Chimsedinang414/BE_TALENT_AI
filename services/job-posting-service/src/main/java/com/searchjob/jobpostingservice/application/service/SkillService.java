package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;
import com.searchjob.jobpostingservice.application.command.SkillUpsertRequest;
import com.searchjob.jobpostingservice.domain.model.Skill;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.JobRequirementSkillRepository;
import com.searchjob.jobpostingservice.application.port.SkillRepository;

import static com.searchjob.jobpostingservice.application.service.CatalogService.SkillResponse;

public class SkillService implements com.searchjob.jobpostingservice.application.usecase.SkillUseCase {
    private final SkillRepository skills;
    private final JobRequirementSkillRepository requirements;

    public SkillService(SkillRepository skills, JobRequirementSkillRepository requirements) {
        this.skills = skills;
        this.requirements = requirements;
    }

    public SkillResponse get(Long id) {
        return response(require(id));
    }

    public SkillResponse create(SkillUpsertRequest request) {
        if (skills.existsBySkillNameIgnoreCase(request.skillName())) throw duplicate();
        var skill = new Skill();
        skill.setSkillName(request.skillName());
        return response(skills.saveAndFlush(skill));
    }

    public SkillResponse update(Long id, SkillUpsertRequest request) {
        var skill = require(id);
        if (skills.existsBySkillNameIgnoreCaseAndSkillIdNot(request.skillName(), id)) throw duplicate();
        skill.setSkillName(request.skillName());
        return response(skills.saveAndFlush(skill));
    }

    public void delete(Long id) {
        var skill = require(id);
        if (requirements.existsBySkill_SkillId(id)) {
            throw new JobException(CONFLICT, "SKILL_IN_USE", "Skill is used by a job and cannot be deleted");
        }
        skills.delete(skill);
        skills.flush();
    }

    private Skill require(Long id) {
        return skills.findById(id).orElseThrow(() ->
                new JobException(NOT_FOUND, "SKILL_NOT_FOUND", "Skill not found"));
    }

    private static JobException duplicate() {
        return new JobException(CONFLICT, "SKILL_ALREADY_EXISTS", "Skill name already exists", "skillName");
    }

    private static SkillResponse response(Skill skill) {
        return new SkillResponse(skill.getSkillId(), skill.getSkillName());
    }
}
