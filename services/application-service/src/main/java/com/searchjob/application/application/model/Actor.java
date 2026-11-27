package com.searchjob.application.application.model;

import java.util.UUID;

/** The authenticated caller, translated at the transport boundary. */
public record Actor(UUID userId, boolean candidate, boolean recruiter) {}
