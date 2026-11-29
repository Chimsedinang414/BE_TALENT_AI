package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import java.util.*;

public interface CacheInvalidationPort {
    void invalidateAfterCommit(String... names);
}
