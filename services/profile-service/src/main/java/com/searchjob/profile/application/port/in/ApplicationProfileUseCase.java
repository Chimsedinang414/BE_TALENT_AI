package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.*;
import java.util.List;

public interface ApplicationProfileUseCase {
    record Snapshot(Profile profile, Resume resume, List<Education> educations,
                    List<Experience> experiences, List<Certificate> certificates) {}
    Snapshot snapshot(CandidateIdentity candidate, String resumeId);
}
