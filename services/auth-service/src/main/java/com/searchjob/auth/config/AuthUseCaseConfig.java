package com.searchjob.auth.config;

import com.searchjob.auth.application.port.in.AdminUserUseCases;
import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.application.port.in.PasswordUseCases;
import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.in.SeedRbacUseCase;
import com.searchjob.auth.application.port.in.SocialAuthUseCase;
import com.searchjob.auth.application.port.out.AuthOutboxPersistencePort;
import com.searchjob.auth.application.port.out.CompanyOwnershipPort;
import com.searchjob.auth.application.port.out.EmailNotificationPort;
import com.searchjob.auth.application.port.out.LoginAttemptPort;
import com.searchjob.auth.application.port.out.PasswordHasherPort;
import com.searchjob.auth.application.port.out.PasswordResetTokenPersistencePort;
import com.searchjob.auth.application.port.out.PermissionPersistencePort;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.SocialAccountPersistencePort;
import com.searchjob.auth.application.port.out.SocialTokenVerifierPort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TokenRevocationPort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserActionLogPersistencePort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.application.service.AdminUserApplicationService;
import com.searchjob.auth.application.service.AuthApplicationService;
import com.searchjob.auth.application.service.PasswordApplicationService;
import com.searchjob.auth.application.service.RbacApplicationService;
import com.searchjob.auth.application.service.RbacSeedApplicationService;
import com.searchjob.auth.application.service.SocialAuthApplicationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.List;

/**
 * Composition root wiring pure Java application use cases with outbound infrastructure adapters.
 */
@Configuration
public class AuthUseCaseConfig {

    @Bean
    public AuthUseCases authUseCases(
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            PasswordHasherPort passwordHasherPort,
            TokenProviderPort tokenProviderPort,
            TokenRevocationPort tokenRevocationPort,
            TransactionPort transactionPort,
            ObjectProvider<LoginAttemptPort> loginAttemptProvider) {
        return new AuthApplicationService(
                userPort,
                rolePort,
                refreshTokenPort,
                passwordHasherPort,
                tokenProviderPort,
                tokenRevocationPort,
                transactionPort,
                loginAttemptProvider.getIfAvailable()
        );
    }

    @Bean
    public SocialAuthUseCase socialAuthUseCase(
            List<SocialTokenVerifierPort> verifiers,
            SocialAccountPersistencePort socialAccountPort,
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            TokenProviderPort tokenProviderPort,
            TransactionPort transactionPort) {
        return new SocialAuthApplicationService(
                verifiers,
                socialAccountPort,
                userPort,
                rolePort,
                refreshTokenPort,
                tokenProviderPort,
                transactionPort
        );
    }

    @Bean
    public PasswordUseCases passwordUseCases(
            UserPersistencePort userPort,
            PasswordResetTokenPersistencePort passwordResetTokenPort,
            RefreshTokenPersistencePort refreshTokenPort,
            PasswordHasherPort passwordHasherPort,
            ObjectProvider<EmailNotificationPort> emailNotificationProvider,
            TransactionPort transactionPort) {
        return new PasswordApplicationService(
                userPort,
                passwordResetTokenPort,
                refreshTokenPort,
                passwordHasherPort,
                emailNotificationProvider.getIfAvailable(),
                transactionPort
        );
    }

    @Bean
    public RbacUseCases rbacUseCases(
            UserPersistencePort userPort,
            TransactionPort transactionPort) {
        return new RbacApplicationService(userPort, transactionPort);
    }

    @Bean
    public SeedRbacUseCase seedRbacUseCase(
            RolePersistencePort rolePort,
            PermissionPersistencePort permissionPort,
            TransactionPort transactionPort) {
        return new RbacSeedApplicationService(rolePort, permissionPort, transactionPort);
    }

    @Bean
    public AdminUserUseCases adminUserUseCases(
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            TokenRevocationPort tokenRevocationPort,
            TokenProviderPort tokenProviderPort,
            UserActionLogPersistencePort actionLogPort,
            AuthOutboxPersistencePort outboxPort,
            CompanyOwnershipPort companyOwnershipPort,
            TransactionPort transactionPort) {
        return new AdminUserApplicationService(
                userPort,
                rolePort,
                refreshTokenPort,
                tokenRevocationPort,
                tokenProviderPort,
                actionLogPort,
                outboxPort,
                companyOwnershipPort,
                transactionPort,
                Clock.systemUTC()
        );
    }
}
