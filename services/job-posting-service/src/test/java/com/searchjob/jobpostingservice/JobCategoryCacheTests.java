package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.infrastructure.client.CompanyClient;
import com.searchjob.jobpostingservice.application.command.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.domain.model.JobCategory;
import com.searchjob.jobpostingservice.application.port.JobCategoryRepository;
import com.searchjob.jobpostingservice.application.port.JobPostRepository;
import com.searchjob.jobpostingservice.application.port.IndustryStatePort;
import com.searchjob.jobpostingservice.infrastructure.cache.SpringCacheInvalidationAdapter;
import com.searchjob.jobpostingservice.application.service.JobCategoryService;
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
                mock(IndustryStatePort.class), new SpringCacheInvalidationAdapter(manager));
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
