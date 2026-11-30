package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.domain.model.PagedResult;

import java.util.List;
import java.util.function.Function;

/** Standard paginated response payload matching TalentAI API contract. */
public record AdminPageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static <S, T> AdminPageResponse<T> from(PagedResult<S> source, Function<S, T> mapper) {
        return new AdminPageResponse<>(
                source.items().stream().map(mapper).toList(),
                source.page(),
                source.size(),
                source.totalElements(),
                source.totalPages()
        );
    }
}
