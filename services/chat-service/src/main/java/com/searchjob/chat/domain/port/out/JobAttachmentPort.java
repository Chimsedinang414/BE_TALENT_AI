package com.searchjob.chat.domain.port.out;

import com.searchjob.chat.domain.model.AttachedJob;

public interface JobAttachmentPort {
    AttachedJob verifyPublished(String jobId, String companyId);
}
