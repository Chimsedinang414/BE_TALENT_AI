package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import java.util.*;

public interface JobCategoryRepository {
    Optional<JobCategory> findById(Long id);
    List<JobCategory> findActive();
    PageResponse<JobCategory> search(String keyword, Long industryId, Boolean active, int page, int size);
    boolean existsByCategoryNameIgnoreCase(String name);
    boolean existsByCategoryNameIgnoreCaseAndCategoryIdNot(String name, Long id);
    JobCategory saveAndFlush(JobCategory category);
    void delete(JobCategory category);
    void flush();
    int detachIndustry(Long id);
}
