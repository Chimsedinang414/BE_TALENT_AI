package com.searchjob.auth.domain.model;

/** Pure domain value object pairing an authenticated user with issued tokens. */
public record AuthResult(
        User user,
        TokenPair tokens
) {}
