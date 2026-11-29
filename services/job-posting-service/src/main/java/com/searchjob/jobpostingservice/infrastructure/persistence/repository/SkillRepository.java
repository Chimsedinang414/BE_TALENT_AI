package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.Skill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SkillRepository extends JpaRepository<Skill, Long> {
    boolean existsBySkillNameIgnoreCase(String skillName);
    boolean existsBySkillNameIgnoreCaseAndSkillIdNot(String skillName, Long skillId);
    org.springframework.data.domain.Page<Skill> findBySkillNameContainingIgnoreCase(String name, org.springframework.data.domain.Pageable pageable);
}
