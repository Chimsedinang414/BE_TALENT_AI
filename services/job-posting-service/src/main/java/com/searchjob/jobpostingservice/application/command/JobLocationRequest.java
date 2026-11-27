package com.searchjob.jobpostingservice.application.command;

public record JobLocationRequest(Long provinceId,
        Long wardId, String addressLine) {}
