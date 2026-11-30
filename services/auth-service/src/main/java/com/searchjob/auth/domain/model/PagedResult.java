package com.searchjob.auth.domain.model;

import java.util.List;

/** Transport-agnostic pagination container for domain and application queries. */
public record PagedResult<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
