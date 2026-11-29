package com.searchjob.company.adapter.in.web;

import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.model.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.*;

final class WebMapping {
    private WebMapping() {}
    static RequestContext context(HttpServletRequest request) {
        if (request == null) return null;
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank()) ip = request.getRemoteAddr();
        else if (ip.contains(",")) ip = ip.split(",")[0].trim();
        return new RequestContext(ip, request.getHeader("User-Agent"));
    }
    static <T> Page<T> page(PageResult<T> result) {
        var query = result.query();
        var sort = Sort.by(query.order().stream().map(field -> field.startsWith("-")
                ? Sort.Order.desc(field.substring(1)) : Sort.Order.asc(field)).toList());
        return new PageImpl<>(result.content(), PageRequest.of(query.page(), query.size(), sort), result.totalElements());
    }
}
