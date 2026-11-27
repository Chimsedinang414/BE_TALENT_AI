package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.command.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.application.result.AdminJobCategoryResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.port.JobCategoryRepository;
import com.searchjob.jobpostingservice.application.port.JobPostRepository;
import com.searchjob.jobpostingservice.application.port.CacheInvalidationPort;
import com.searchjob.jobpostingservice.application.port.IndustryStatePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.searchjob.jobpostingservice.application.service.JobCategoryService;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedJobCategoryService extends JobCategoryService {
    public ManagedJobCategoryService(JobCategoryRepository categories, JobPostRepository jobs, CompanyPort company,
                              IndustryStatePort industries, CacheInvalidationPort caches) { super(categories, jobs, company, industries, caches); }

    @Override
    public PageResponse<AdminJobCategoryResponse> list(String q, Long industryId, Boolean active, int page, int size) { return super.list(q, industryId, active, page, size); }

    @Override
    public AdminJobCategoryResponse get(Long id) { return super.get(id); }

    @Override
    @Transactional
    public AdminJobCategoryResponse create(JobCategoryUpsertRequest request) { return super.create(request); }

    @Override
    @Transactional
    public AdminJobCategoryResponse update(Long id, JobCategoryUpsertRequest request) { return super.update(id, request); }

    @Override
    @Transactional
    public void delete(Long id) { super.delete(id); }

    @Override
    @Transactional
    public void detachDeletedIndustry(Long industryId) { super.detachDeletedIndustry(industryId); }
}
