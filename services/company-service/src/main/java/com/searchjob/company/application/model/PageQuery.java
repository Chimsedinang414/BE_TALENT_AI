package com.searchjob.company.application.model;

import java.util.List;

public record PageQuery(int page, int size, List<String> order) {
    public PageQuery {
        if (page < 0) throw new IllegalArgumentException("Page index must not be less than zero");
        if (size < 1) throw new IllegalArgumentException("Page size must not be less than one");
        order = List.copyOf(order);
    }
    public static PageQuery of(int page, int size, String... order) {
        return new PageQuery(page, size, List.of(order));
    }
}
