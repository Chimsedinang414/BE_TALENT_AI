package com.searchjob.auth;

import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.application.port.in.PasswordUseCases;
import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.in.RegisterCommand;
import com.searchjob.auth.application.port.in.SeedRbacUseCase;
import com.searchjob.auth.application.port.in.SocialAuthUseCase;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.RoleName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestExecutionListeners({
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class
})
class AuthServiceContextTest {

    @Autowired
    private AuthUseCases authUseCases;

    @Autowired
    private SocialAuthUseCase socialAuthUseCase;

    @Autowired
    private PasswordUseCases passwordUseCases;

    @Autowired
    private RbacUseCases rbacUseCases;

    @Autowired
    private SeedRbacUseCase seedRbacUseCase;

    @Test
    void contextLoadsAndRegistersAndChecksSeededRbacEndToEndOnH2() {
        assertThat(authUseCases).isNotNull();
        assertThat(socialAuthUseCase).isNotNull();
        assertThat(passwordUseCases).isNotNull();
        assertThat(rbacUseCases).isNotNull();
        assertThat(seedRbacUseCase).isNotNull();

        AuthResult result = authUseCases.register(new RegisterCommand(
                "ctx.candidate@example.com",
                "Password@123",
                "Context User",
                RoleName.CANDIDATE
        ));

        assertThat(result.user().getId()).isNotNull();
        assertThat(result.user().extractRoleNames()).contains("CANDIDATE");
        assertThat(result.tokens().accessToken()).isNotBlank();
        assertThat(rbacUseCases.checkPermission(result.user().getId(), "job_post", "read")).isTrue();
        assertThat(rbacUseCases.checkPermission(result.user().getId(), "user", "manage")).isFalse();
    }
}
