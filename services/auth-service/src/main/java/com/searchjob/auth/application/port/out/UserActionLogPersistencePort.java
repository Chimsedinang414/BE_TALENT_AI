package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;

import java.util.UUID;

/** Outbound persistence port for user moderation action logs. */
public interface UserActionLogPersistencePort {

    UserActionLog save(UserActionLog log);

    PagedResult<UserActionLog> findByUserId(UUID userId, UserActionType action, int page, int size);
}
