package com.searchjob.jobpostingservice.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Setter
@Getter
@Table(
        name = "job_skills",
        schema = "job_posting",
        uniqueConstraints = @UniqueConstraint(
                columnNames = {"job_post_id", "skill_id"}
        ))
public class JobRequirementSkill {
    @Id
    @ManyToOne
    private JobPost jobPost;

    @Id
    @ManyToOne
    private Skill skill;


}
