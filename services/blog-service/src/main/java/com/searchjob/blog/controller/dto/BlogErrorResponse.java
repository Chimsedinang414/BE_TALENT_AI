package com.searchjob.blog.controller.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public final class BlogErrorResponse {
    private BlogErrorResponse() {}

    public static Envelope error(String code, String message) {
        return new Envelope(new Detail(code, message, Instant.now(), null));
    }

    public record Envelope(Detail error) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(String code, String message, Instant timestamp, List<FieldError> fieldErrors) {}

    public record FieldError(String field, String code, String message) {}
}
