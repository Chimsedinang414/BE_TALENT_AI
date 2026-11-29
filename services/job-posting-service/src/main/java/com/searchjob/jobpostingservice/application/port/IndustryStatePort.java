package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import java.util.*;

public interface IndustryStatePort {
    void lockIndustry(Long id);
    void markDeleted(Long id);
    boolean isDeleted(Long id);
}
