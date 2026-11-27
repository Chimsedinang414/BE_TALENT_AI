package com.searchjob.company.adapter.in.web;

import com.searchjob.company.domain.exception.FailureType;
import org.springframework.http.HttpStatus;

final class FailureStatus {
    private FailureStatus() {}
    static HttpStatus of(FailureType type) {
        return HttpStatus.valueOf(type.name());
    }
}
