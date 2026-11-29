package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.SocialUserProfile;

/** Outbound port for verifying external OAuth2 provider tokens. */
public interface SocialTokenVerifierPort {

    AuthProvider getProvider();

    SocialUserProfile verify(String token);
}
