package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.command.JobLocationRequest;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.port.AdministrativeLocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.searchjob.jobpostingservice.domain.model.AdministrativeLocation.Type.*;
import com.searchjob.jobpostingservice.application.service.JobLocationService;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedJobLocationService extends JobLocationService {
    public ManagedJobLocationService(AdministrativeLocationRepository locations) { super(locations); }

    @Override
    public List<LocationResponse> children(Long parentId) { return super.children(parentId); }

    @Override
    public Resolved resolve(List<JobLocationRequest> requested) { return super.resolve(requested); }
}
