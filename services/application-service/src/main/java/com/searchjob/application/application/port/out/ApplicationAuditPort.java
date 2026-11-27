package com.searchjob.application.application.port.out;

import com.searchjob.application.domain.*;
import com.searchjob.application.application.model.*;
import com.searchjob.application.application.model.Responses.*;
import java.util.*;

public interface ApplicationAuditPort {
    void record(JobApplication application, String previous, UUID actor, String note, UUID correlation, String eventType);
}
