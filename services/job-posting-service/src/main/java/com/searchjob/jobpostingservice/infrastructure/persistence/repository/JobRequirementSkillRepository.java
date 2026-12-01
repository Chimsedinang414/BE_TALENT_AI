package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobRequirementSkill;
import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobRequirementSkillId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface JobRequirementSkillRepository extends JpaRepository<JobRequirementSkill, JobRequirementSkillId> {
    boolean existsBySkill_SkillId(Long skillId);
}
