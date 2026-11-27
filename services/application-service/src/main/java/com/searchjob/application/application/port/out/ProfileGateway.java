package com.searchjob.application.application.port.out;

import com.searchjob.application.domain.*;
import com.searchjob.application.application.model.*;
import com.searchjob.application.application.model.Responses.*;
import java.util.*;

public interface ProfileGateway {
    Resume resume(UUID resumeId, UUID userId, String bearer);
    Map<String, Object> candidateSnapshot(UUID userId, String bearer);
    UUID ownCompany(String bearer);
}
