package com.searchjob.application.usecase.gateway;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.*;
import java.util.*;

public interface InterviewQueries {
    Optional<Interview> find(UUID id);
    Page list(Caller caller, Filter filter);
    List<Interview> applicationInterviews(Caller caller, UUID applicationId);
    List<History> history(UUID interviewId);
}
