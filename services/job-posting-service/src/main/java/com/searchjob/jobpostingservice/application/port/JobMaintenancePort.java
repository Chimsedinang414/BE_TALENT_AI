package com.searchjob.jobpostingservice.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
public interface JobMaintenancePort {
    void expireDue(Instant now);
    List<UUID> companiesToRefresh(Instant now);
}
