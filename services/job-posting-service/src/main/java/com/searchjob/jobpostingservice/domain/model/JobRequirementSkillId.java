package com.searchjob.jobpostingservice.domain.model;

import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class JobRequirementSkillId implements java.io.Serializable{

    private UUID jobPostId;

    private Long skillId;

}
