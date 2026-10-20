package com.searchjob.auth.service;

import com.searchjob.auth.entity.Role;
import com.searchjob.auth.entity.RoleName;
import com.searchjob.auth.entity.User;
import com.searchjob.auth.exception.ResourceNotFoundException;
import com.searchjob.auth.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class RbacService {

    private final UserRepository userRepository;

    public RbacService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public boolean checkPermission(UUID userId, String resource, String action) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        boolean isAdmin = user.getRoles().stream()
            .anyMatch(role -> role.getName() == RoleName.ADMIN);
        if (isAdmin) {
            return true;
        }

        String targetPermission = resource + ":" + action;
        String wildcardPermission = resource + ":*";

        return user.getRoles().stream()
            .flatMap(role -> role.getPermissions().stream())
            .anyMatch(p -> p.getPermissionString().equalsIgnoreCase(targetPermission)
                || p.getPermissionString().equalsIgnoreCase(wildcardPermission)
                || p.getPermissionString().equals("*:*")
                || p.getPermissionString().equals("user:manage"));
    }

    @Transactional(readOnly = true)
    public Set<String> getUserRoles(User user) {
        return user.getRoles().stream()
            .map(Role::getName)
            .map(Enum::name)
            .collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public Set<String> getUserPermissions(User user) {
        Set<String> permissions = new HashSet<>();
        user.getRoles().forEach(role -> {
            role.getPermissions().forEach(p -> permissions.add(p.getPermissionString()));
        });
        return permissions;
    }
}
