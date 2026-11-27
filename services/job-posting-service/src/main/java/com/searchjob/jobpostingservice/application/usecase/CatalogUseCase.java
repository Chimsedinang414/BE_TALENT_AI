package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.port.*;
import java.util.List;
import com.searchjob.jobpostingservice.application.service.CatalogService.*;

public interface CatalogUseCase {
    List<CategoryResponse> categories();
    PageResponse<SkillResponse> skills(String keyword, int page, int size);
}
