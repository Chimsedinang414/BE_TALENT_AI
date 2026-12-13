package com.searchjob.chat.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * Generic cursor-paginated result slice.
 */
public record CursorPage<T>(
        List<T> items,
        String nextCursor,
        boolean hasMore
) {
}

