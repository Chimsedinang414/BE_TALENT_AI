package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.command.JobLocationRequest;
import com.searchjob.jobpostingservice.domain.model.*;
import java.util.*;
import static com.searchjob.jobpostingservice.domain.model.AdministrativeLocation.Type.*;
import com.searchjob.jobpostingservice.application.service.JobLocationService.*;

public interface JobLocationUseCase {
    List<LocationResponse> children(Long parentId);
    Resolved resolve(List<JobLocationRequest> requested);
}
