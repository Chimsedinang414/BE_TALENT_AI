package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.*;

public final class PageMapping {
    private PageMapping() {}
    public static Sort sort(List<String> fields) {
        return Sort.by(fields.stream().map(field -> field.startsWith("-")
                ? Sort.Order.desc(field.substring(1)) : Sort.Order.asc(field)).toList());
    }
    public static Pageable pageable(PageQuery query) {
        return PageRequest.of(query.page(), query.size(), sort(query.order()));
    }
    public static <E,D> PageResult<D> result(Page<E> page, PageQuery query, Function<E,D> mapper) {
        return new PageResult<>(page.getContent().stream().map(mapper).toList(), page.getTotalElements(), query);
    }
}
