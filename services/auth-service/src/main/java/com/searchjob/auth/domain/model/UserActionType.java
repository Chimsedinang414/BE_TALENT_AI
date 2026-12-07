package com.searchjob.auth.domain.model;

/** Administrative actions recorded in user moderation history. */
public enum UserActionType {
    LOCK,
    UNLOCK,
    ROLE_UPDATE,
    ACCOUNT_DELETE
}
