package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.*;
import java.util.*;

@Component
public class JobRequirementSkillPersistenceAdapter implements com.searchjob.jobpostingservice.application.port.JobRequirementSkillRepository {
    private final JobRequirementSkillRepository repository;
    public JobRequirementSkillPersistenceAdapter(JobRequirementSkillRepository repository) { this.repository = repository; }
    public boolean existsBySkill_SkillId(Long id) { return repository.existsBySkill_SkillId(id); }
}
