package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.RoleName;

/** Input command for Google/Facebook OAuth2 authentication. */
public record SocialLoginCommand(
        AuthProvider provider,
        String token,
        RoleName role
) {}
