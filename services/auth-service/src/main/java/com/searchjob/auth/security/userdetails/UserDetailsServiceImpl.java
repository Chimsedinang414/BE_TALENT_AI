package com.searchjob.auth.security.userdetails;

import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.model.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserPersistencePort userPort;

    public UserDetailsServiceImpl(UserPersistencePort userPort) {
        this.userPort = userPort;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userPort.findByEmail(email)
            .orElseThrow(() -> new UsernameNotFoundException("User not found with email: " + email));

        return CustomUserDetails.build(user);
    }

    public UserDetails loadUserById(UUID userId) {
        User user = userPort.findById(userId)
            .orElseThrow(() -> new UsernameNotFoundException("User not found with ID: " + userId));

        return CustomUserDetails.build(user);
    }
}
