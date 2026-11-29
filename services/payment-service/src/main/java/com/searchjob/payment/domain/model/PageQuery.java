package com.searchjob.payment.domain.model;

/** Framework-agnostic pagination parameters. */
public record PageQuery(int page, int size) {
    public PageQuery {
        page = Math.max(0, page);
        size = size <= 0 ? 20 : Math.min(size, 200);
    }

    public static PageQuery of(int page, int size) {
        return new PageQuery(page, size);
    }
}
