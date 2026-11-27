package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@Entity
@Setter
@Getter
@Table(
        name = "job_requirement_skills",
        schema = "jobs",
        uniqueConstraints = @UniqueConstraint(
                columnNames = {"job_post_id", "skill_id"}
        ))
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class JobRequirementSkill {
    @EmbeddedId
    @EqualsAndHashCode.Include
    private JobRequirementSkillId id = new JobRequirementSkillId();

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("jobPostId")
    @JoinColumn(name = "job_post_id")
    private JobPost jobPost;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("skillId")
    @JoinColumn(name = "skill_id")
    private Skill skill;

}
