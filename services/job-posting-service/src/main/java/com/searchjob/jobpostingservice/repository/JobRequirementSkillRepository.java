package com.searchjob.jobpostingservice.repository;

import com.searchjob.jobpostingservice.entity.JobRequirementSkill;
import com.searchjob.jobpostingservice.entity.JobRequirementSkillId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface JobRequirementSkillRepository extends JpaRepository<JobRequirementSkill, JobRequirementSkillId> {
    boolean existsBySkill_SkillId(Long skillId);
}
