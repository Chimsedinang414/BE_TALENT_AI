package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.dto.request.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.entity.JobCategory;
import com.searchjob.jobpostingservice.repository.JobCategoryRepository;
import com.searchjob.jobpostingservice.repository.JobPostRepository;
import com.searchjob.jobpostingservice.service.JobCategoryService;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobCategoryCacheTests {
    @Test void clearsCachesOnlyAfterCommittedWrites() {
        var repository = mock(JobCategoryRepository.class);
        when(repository.saveAndFlush(any(JobCategory.class))).thenAnswer(call -> call.getArgument(0));
        var manager = mock(CacheManager.class);
        var catalog = mock(Cache.class);
        var search = mock(Cache.class);
        when(manager.getCache("jobCatalog")).thenReturn(catalog);
        when(manager.getCache("jobSearch")).thenReturn(search);
        var service = new JobCategoryService(repository, mock(JobPostRepository.class), mock(CompanyClient.class),
                mock(JdbcTemplate.class), manager);
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.create(new JobCategoryUpsertRequest("Engineer", null, null, null));
            verifyNoInteractions(catalog, search);
            TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
            verify(catalog).clear();
            verify(search).clear();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
