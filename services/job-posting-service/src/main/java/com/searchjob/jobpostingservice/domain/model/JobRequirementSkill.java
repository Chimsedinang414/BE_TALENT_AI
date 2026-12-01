package com.searchjob.jobpostingservice.domain.model;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter

@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class JobRequirementSkill {

    @EqualsAndHashCode.Include
    private JobRequirementSkillId id = new JobRequirementSkillId();

    private JobPost jobPost;

    private Skill skill;

}
