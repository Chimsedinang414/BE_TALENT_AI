package com.searchjob.jobpostingservice.infrastructure.persistence;

import com.searchjob.jobpostingservice.application.result.PageResponse;
import org.springframework.data.domain.Page;

public final class PageMapping {
    private PageMapping() {}
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
