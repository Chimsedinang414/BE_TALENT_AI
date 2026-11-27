package com.searchjob.application.application.port.in;

import com.searchjob.application.application.model.Actor;
import com.searchjob.application.application.model.Commands.*;
import com.searchjob.application.application.model.Responses.*;
import com.searchjob.application.domain.*;
import java.util.*;

public interface ApplicationUseCases {
    ApplicationView submit(UUID user, String bearer, Submit request, UUID correlation);
    PageData<ApplicationView> candidateList(UUID user, ApplicationStatus status, int page, int size);
    PageData<ApplicationView> recruiterList(UUID jobId, String bearer, ApplicationStatus status, int page, int size);
    ApplicationView detail(UUID id, Actor actor, String bearer);
    Download download(UUID id, Actor actor, String bearer);
    List<History> history(UUID id, Actor actor, String bearer);
    ApplicationView withdraw(UUID id, UUID user, Withdraw request, UUID correlation);
    ApplicationView update(UUID id, UUID user, String bearer, UpdateStatus request, UUID correlation);
    record MatchingInput(JobApplication application, Download download) {}
    MatchingInput matchingInput(UUID id);
}
