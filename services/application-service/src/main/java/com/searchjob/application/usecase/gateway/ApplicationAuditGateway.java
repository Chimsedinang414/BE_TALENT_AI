package com.searchjob.application.usecase.gateway;

import com.searchjob.application.domain.JobApplication;
import java.util.UUID;

public interface ApplicationAuditGateway {
    void record(JobApplication application, String previous, UUID actor, String note, UUID correlation, String eventType);
}
