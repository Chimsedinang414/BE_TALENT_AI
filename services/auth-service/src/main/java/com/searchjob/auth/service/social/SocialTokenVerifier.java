package com.searchjob.auth.service.social;

import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.entity.AuthProvider;

public interface SocialTokenVerifier {

    AuthProvider getProvider();

    SocialUserProfile verify(String token);
}
