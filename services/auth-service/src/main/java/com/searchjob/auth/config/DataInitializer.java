package com.searchjob.auth.config;

import com.searchjob.auth.entity.Permission;
import com.searchjob.auth.entity.Role;
import com.searchjob.auth.entity.RoleName;
import com.searchjob.auth.repository.PermissionRepository;
import com.searchjob.auth.repository.RoleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@Order(0)
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;

    public DataInitializer(RoleRepository roleRepository, PermissionRepository permissionRepository) {
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        log.info("[DataInitializer] Verifying and initializing roles and permissions...");

        Permission jobCreate = getOrCreatePermission("job_post", "create", "Create job postings");
        Permission jobRead = getOrCreatePermission("job_post", "read", "View job postings");
        Permission jobUpdate = getOrCreatePermission("job_post", "update", "Update own job postings");
        Permission jobDelete = getOrCreatePermission("job_post", "delete", "Delete own job postings");

        Permission appCreate = getOrCreatePermission("application", "create", "Submit job application");
        Permission appRead = getOrCreatePermission("application", "read", "Read job applications");
        Permission appUpdate = getOrCreatePermission("application", "update", "Update application status");
        Permission appDelete = getOrCreatePermission("application", "delete", "Withdraw job application");

        Permission profileRead = getOrCreatePermission("profile", "read", "View user profile");
        Permission profileUpdate = getOrCreatePermission("profile", "update", "Update user profile");

        Permission companyCreate = getOrCreatePermission("company", "create", "Register company");
        Permission companyRead = getOrCreatePermission("company", "read", "View company details");
        Permission companyUpdate = getOrCreatePermission("company", "update", "Update company details");

        Permission userManage = getOrCreatePermission("user", "manage", "Administrator user management");

        Set<Permission> allPermissions = new HashSet<>(List.of(
            jobCreate, jobRead, jobUpdate, jobDelete,
            appCreate, appRead, appUpdate, appDelete,
            profileRead, profileUpdate,
            companyCreate, companyRead, companyUpdate,
            userManage
        ));
        getOrCreateRole(RoleName.ADMIN, "System Administrator with full access", allPermissions);

        Set<Permission> recruiterPermissions = new HashSet<>(List.of(
            jobCreate, jobRead, jobUpdate, jobDelete,
            appRead, appUpdate,
            companyCreate, companyRead, companyUpdate,
            profileRead
        ));
        getOrCreateRole(RoleName.RECRUITER, "Recruiter and employer managing job postings and candidates", recruiterPermissions);

        Set<Permission> candidatePermissions = new HashSet<>(List.of(
            jobRead,
            appCreate, appRead, appDelete,
            profileRead, profileUpdate,
            companyRead
        ));
        getOrCreateRole(RoleName.CANDIDATE, "Job seeker candidate applying for jobs", candidatePermissions);

        log.info("[DataInitializer] Roles and permissions successfully synchronized");
    }

    private Permission getOrCreatePermission(String resource, String action, String description) {
        return permissionRepository.findByResourceAndAction(resource, action)
            .orElseGet(() -> permissionRepository.save(
                Permission.builder()
                    .resource(resource)
                    .action(action)
                    .description(description)
                    .build()
            ));
    }

    private Role getOrCreateRole(RoleName name, String description, Set<Permission> permissions) {
        return roleRepository.findByName(name)
            .map(role -> {
                role.getPermissions().addAll(permissions);
                return roleRepository.save(role);
            })
            .orElseGet(() -> roleRepository.save(
                Role.builder()
                    .name(name)
                    .description(description)
                    .permissions(permissions)
                    .build()
            ));
    }
}
