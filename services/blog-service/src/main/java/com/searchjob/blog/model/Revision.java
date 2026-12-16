package com.searchjob.blog.model;

import java.time.Instant;

public record Revision(Action action, String actorId, Instant occurredAt, long version, Status fromStatus,
                       Status toStatus) {}
