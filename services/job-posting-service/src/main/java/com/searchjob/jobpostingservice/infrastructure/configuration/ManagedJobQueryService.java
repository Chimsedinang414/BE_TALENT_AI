package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.JobPostRepository;
import com.searchjob.jobpostingservice.application.result.JobSnapshotResult;
import com.searchjob.jobpostingservice.application.result.JobStatusResult;
import com.searchjob.jobpostingservice.application.service.JobQueryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.UUID;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ManagedJobQueryService extends JobQueryService {
    public ManagedJobQueryService(JobPostRepository jobs, CompanyPort companies, Clock clock) {
        super(jobs, companies, clock);
    }
    @Override public JobStatusResult status(UUID id) { return super.status(id); }
    @Override public JobSnapshotResult snapshot(UUID id) { return super.snapshot(id); }
}
