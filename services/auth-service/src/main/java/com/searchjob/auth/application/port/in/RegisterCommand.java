package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.RoleName;

/** Input command for local account registration. */
public record RegisterCommand(
        String email,
        String password,
        String displayName,
        RoleName role
) {}
