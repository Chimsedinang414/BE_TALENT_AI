package com.searchjob.application.application.port.out;

import com.searchjob.application.domain.*;
import com.searchjob.application.application.model.*;
import com.searchjob.application.application.model.Responses.*;
import java.util.*;

public interface ResumeStoragePort {
    String copy(UUID applicationId, UUID applicant, Resume resume);
    void discard(String key);
    Download download(JobApplication application);
}
