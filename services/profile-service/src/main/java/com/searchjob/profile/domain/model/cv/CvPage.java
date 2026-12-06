package com.searchjob.profile.domain.model.cv;

import java.util.List;

/**
 * Framework-agnostic paginated slice of domain items.
 */
public record CvPage<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public CvPage {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public boolean hasNext() {
        return page + 1 < totalPages;
    }
}
