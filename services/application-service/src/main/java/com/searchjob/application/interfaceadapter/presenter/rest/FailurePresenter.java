package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.domain.ApplicationException;

public final class FailurePresenter {
    private FailurePresenter() {}
    public static int status(ApplicationException failure) {
        return switch (failure.kind()) {
            case INVALID_INPUT -> 400;
            case UNAUTHENTICATED -> 401;
            case FORBIDDEN -> 403;
            case NOT_FOUND -> 404;
            case CONFLICT -> 409;
            case UNAVAILABLE -> 503;
        };
    }
}
