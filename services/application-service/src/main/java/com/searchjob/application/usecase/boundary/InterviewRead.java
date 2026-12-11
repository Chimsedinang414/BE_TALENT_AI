package com.searchjob.application.usecase.boundary;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.*;
import java.util.*;

public interface InterviewRead {
    Interview detail(Caller caller, UUID id);
    Page list(Caller caller, Filter filter);
    List<History> history(Caller caller, UUID id);
    List<Interview> applicationInterviews(Caller caller, UUID applicationId);
}
