package com.searchjob.jobpostingservice.infrastructure.persistence;

import com.searchjob.jobpostingservice.application.port.JobEvidenceEncoder;
import com.searchjob.jobpostingservice.application.result.AdminJobDetailResponse;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import java.time.Instant;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class JsonJobEvidenceEncoder implements JobEvidenceEncoder {
    private final ObjectMapper mapper;
    public JsonJobEvidenceEncoder(ObjectMapper mapper) { this.mapper = mapper; }

    @Override
    public String encode(JobPost job, Instant capturedAt) {
        var content = mapper.valueToTree(AdminJobDetailResponse.from(job, capturedAt));
        // Evidence returned to the reporter contains posting content, never private admin notes.
        for (var field : java.util.List.of("reviewedBy", "reviewedAt", "moderationNote", "hiddenBy",
                "hiddenAt", "hiddenReason", "deletedBy", "deletedAt", "deleteReason", "closeReason")) {
            ((tools.jackson.databind.node.ObjectNode) content).remove(field);
        }
        ((tools.jackson.databind.node.ObjectNode) content).put("capturedAt", capturedAt.toString());
        return mapper.writeValueAsString(content);
    }
}
