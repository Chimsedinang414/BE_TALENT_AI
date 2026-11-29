package com.searchjob.payment.domain.model;

import java.util.List;
import java.util.function.Function;

/** Framework-agnostic paginated query result. */
public record PagedResult<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public PagedResult {
        content = content != null ? List.copyOf(content) : List.of();
    }

    public <R> PagedResult<R> map(Function<T, R> mapper) {
        return new PagedResult<>(
                content.stream().map(mapper).toList(),
                page,
                size,
                totalElements,
                totalPages
        );
    }

    public static <T> PagedResult<T> empty(PageQuery query) {
        return new PagedResult<>(List.of(), query.page(), query.size(), 0L, 0);
    }
}
