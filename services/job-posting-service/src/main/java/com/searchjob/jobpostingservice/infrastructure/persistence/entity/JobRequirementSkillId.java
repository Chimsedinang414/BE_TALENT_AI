package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class JobRequirementSkillId implements java.io.Serializable{

    @Column(name = "job_post_id")
    private UUID jobPostId;

    @Column(name = "skill_id")
    private Long skillId;

}
