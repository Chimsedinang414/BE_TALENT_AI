package com.searchjob.application.usecase.model;

import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;

/** Internal projection. The private storage key must never enter a transport response. */
public record ApplicationReadModel(ApplicationData data, ResumeReference resume) {}
