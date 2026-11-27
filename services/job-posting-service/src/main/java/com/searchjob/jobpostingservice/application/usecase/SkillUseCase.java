package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.command.SkillUpsertRequest;
import static com.searchjob.jobpostingservice.application.service.CatalogService.SkillResponse;
import com.searchjob.jobpostingservice.application.service.SkillService.*;

public interface SkillUseCase {
    SkillResponse get(Long id);
    SkillResponse create(SkillUpsertRequest request);
    SkillResponse update(Long id, SkillUpsertRequest request);
    void delete(Long id);
}
