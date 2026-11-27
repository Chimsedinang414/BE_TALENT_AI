package com.searchjob.company.application.model;

import java.util.List;
import java.util.function.Function;

public record PageResult<T>(List<T> content, long totalElements, PageQuery query) {
    public PageResult { content = List.copyOf(content); }
    public List<T> getContent() { return content; }
    public long getTotalElements() { return totalElements; }
    public int getTotalPages() { return (int) Math.ceil((double) totalElements / query.size()); }
    public <R> PageResult<R> map(Function<T, R> mapper) {
        return new PageResult<>(content.stream().map(mapper).toList(), totalElements, query);
    }
}
