package com.searchjob.application.application.port.out;

import com.searchjob.application.domain.*;
import com.searchjob.application.application.model.*;
import com.searchjob.application.application.model.Responses.*;
import java.util.*;

public interface JobGateway {
    record JobStatus(String jobId, String companyId, boolean accepting) {}
    record JobSnapshot(String jobId, String companyId, String title, String companyName,
            String location, String employmentType, String experienceLevel, List<String> requiredSkills, String snapshotAt) {}
    JobStatus status(UUID jobId);
    JobSnapshot snapshot(UUID jobId);
}
