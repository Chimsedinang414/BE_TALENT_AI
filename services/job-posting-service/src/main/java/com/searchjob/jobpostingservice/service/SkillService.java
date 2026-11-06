package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.dto.request.SkillUpsertRequest;
import com.searchjob.jobpostingservice.entity.Skill;
import com.searchjob.jobpostingservice.exception.JobException;
import com.searchjob.jobpostingservice.repository.JobRequirementSkillRepository;
import com.searchjob.jobpostingservice.repository.SkillRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.searchjob.jobpostingservice.service.CatalogService.SkillResponse;

@Service
@Transactional(readOnly = true)
public class SkillService {
    private final SkillRepository skills;
    private final JobRequirementSkillRepository requirements;

    public SkillService(SkillRepository skills, JobRequirementSkillRepository requirements) {
        this.skills = skills;
        this.requirements = requirements;
    }

    public SkillResponse get(Long id) {
        return response(require(id));
    }

    @Transactional
    public SkillResponse create(SkillUpsertRequest request) {
        if (skills.existsBySkillNameIgnoreCase(request.skillName())) throw duplicate();
        var skill = new Skill();
        skill.setSkillName(request.skillName());
        return response(skills.saveAndFlush(skill));
    }

    @Transactional
    public SkillResponse update(Long id, SkillUpsertRequest request) {
        var skill = require(id);
        if (skills.existsBySkillNameIgnoreCaseAndSkillIdNot(request.skillName(), id)) throw duplicate();
        skill.setSkillName(request.skillName());
        return response(skills.saveAndFlush(skill));
    }

    @Transactional
    public void delete(Long id) {
        var skill = require(id);
        if (requirements.existsBySkill_SkillId(id)) {
            throw new JobException(HttpStatus.CONFLICT, "SKILL_IN_USE", "Skill is used by a job and cannot be deleted");
        }
        skills.delete(skill);
        skills.flush();
    }

    private Skill require(Long id) {
        return skills.findById(id).orElseThrow(() ->
                new JobException(HttpStatus.NOT_FOUND, "SKILL_NOT_FOUND", "Skill not found"));
    }

    private static JobException duplicate() {
        return new JobException(HttpStatus.CONFLICT, "SKILL_ALREADY_EXISTS", "Skill name already exists", "skillName");
    }

    private static SkillResponse response(Skill skill) {
        return new SkillResponse(skill.getSkillId(), skill.getSkillName());
    }
}
