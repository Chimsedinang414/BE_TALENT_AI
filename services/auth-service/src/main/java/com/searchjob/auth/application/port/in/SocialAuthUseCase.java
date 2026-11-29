package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.AuthResult;

/** Inbound port for authenticating or registering users via OAuth2 providers. */
public interface SocialAuthUseCase {

    AuthResult loginWithSocial(SocialLoginCommand command);
}
