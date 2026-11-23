package com.searchjob.jobpostingservice.dto.response;

import org.springframework.data.domain.Page;
import java.io.Serializable;
import java.util.List;

public record PageResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages) implements Serializable {
    public static <T> PageResponse<T> from(Page<T> result) {
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }
}
