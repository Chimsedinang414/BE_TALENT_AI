package com.searchjob.auth.config;

import com.searchjob.auth.entity.Role;
import com.searchjob.auth.entity.RoleName;
import com.searchjob.auth.entity.User;
import com.searchjob.auth.repository.RoleRepository;
import com.searchjob.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocalAdminInitializerTest {
    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final String email = "admin.local.1234abcd@talentai.test";
    private final String password = "Development-Password-123!";

    @Test void createsASeparateAdminWithAnEncodedPassword() {
        var role = Role.builder().name(RoleName.ADMIN).build();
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
