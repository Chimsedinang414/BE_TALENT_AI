package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.command.SkillUpsertRequest;
import com.searchjob.jobpostingservice.application.port.JobRequirementSkillRepository;
import com.searchjob.jobpostingservice.application.port.SkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.searchjob.jobpostingservice.application.service.CatalogService.SkillResponse;
import com.searchjob.jobpostingservice.application.service.SkillService;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedSkillService extends SkillService {
    public ManagedSkillService(SkillRepository skills, JobRequirementSkillRepository requirements) { super(skills, requirements); }

    @Override
    public SkillResponse get(Long id) { return super.get(id); }

    @Override
    @Transactional
    public SkillResponse create(SkillUpsertRequest request) { return super.create(request); }

    @Override
    @Transactional
    public SkillResponse update(Long id, SkillUpsertRequest request) { return super.update(id, request); }

    @Override
    @Transactional
    public void delete(Long id) { super.delete(id); }
}
