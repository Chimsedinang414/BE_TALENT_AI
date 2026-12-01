package com.searchjob.auth.config;

import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocalAdminInitializerTest {
    private final UserPersistencePort users = mock(UserPersistencePort.class);
    private final RolePersistencePort roles = mock(RolePersistencePort.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final String email = "admin.local.1234abcd@talentai.test";
    private final String password = "Development-Password-123!";

    @Test void createsASeparateAdminWithAnEncodedPassword() {
        var role = new Role();
        role.setName(RoleName.ADMIN);
        when(roles.findByName(RoleName.ADMIN)).thenReturn(Optional.of(role));
        when(encoder.encode(password)).thenReturn("encoded-password");
        new LocalAdminInitializer(users, roles, encoder, email, password).run();
        var saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertEquals(email, saved.getValue().getEmail());
        assertEquals("encoded-password", saved.getValue().getPasswordHash());
        assertTrue(saved.getValue().getRoles().contains(role));
    }

    @Test void neverResetsOrPromotesAnExistingAccount() {
        when(users.existsByEmail(email)).thenReturn(true);
        new LocalAdminInitializer(users, roles, encoder, email, password).run();
        verify(users, never()).save(any());
        verifyNoInteractions(roles, encoder);
    }

    @Test void refusesMissingCredentialsOrAnOrdinaryEmail() {
        assertThrows(IllegalStateException.class,
                () -> new LocalAdminInitializer(users, roles, encoder, "admin@talentai.vn", password).run());
        assertThrows(IllegalStateException.class,
                () -> new LocalAdminInitializer(users, roles, encoder, email, "").run());
        verifyNoInteractions(users, roles, encoder);
    }

    @Test void acceptsAnExistingRenamedDevAccountWithoutChangingIt() {
        var renamedEmail = "admin.local@talentai.test";
        when(users.existsByEmail(renamedEmail)).thenReturn(true);
        new LocalAdminInitializer(users, roles, encoder, renamedEmail, "DevPass!").run();
        verify(users, never()).save(any());
        verifyNoInteractions(roles, encoder);
    }

    @Test void neverCreatesAnAccountWithTheShortAlias() {
        assertThrows(IllegalStateException.class,
                () -> new LocalAdminInitializer(users, roles, encoder, "admin.local@talentai.test", password).run());
        verify(users, never()).save(any());
        verifyNoInteractions(roles, encoder);
    }

    @Test void keepsStrongCredentialsRequiredForAutomaticCreation() {
        assertThrows(IllegalStateException.class,
                () -> new LocalAdminInitializer(users, roles, encoder, email, "DevPass!").run());
        verify(users, never()).save(any());
        verifyNoInteractions(roles, encoder);
    }

    @Test void rejectsInvalidPasswordLengthsEvenForTheLocalAlias() {
        for (var invalid : new String[] { "short", "x".repeat(101) }) {
            assertThrows(IllegalStateException.class,
                    () -> new LocalAdminInitializer(users, roles, encoder, "admin.local@talentai.test", invalid).run());
        }
        verifyNoInteractions(users, roles, encoder);
    }
}
