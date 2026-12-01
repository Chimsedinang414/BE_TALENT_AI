package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.SeedRbacUseCase;
import com.searchjob.auth.application.port.out.PermissionPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.domain.model.Permission;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure Java application service synchronizing default roles and permissions. */
public class RbacSeedApplicationService implements SeedRbacUseCase {

    private static final Logger log = LoggerFactory.getLogger(RbacSeedApplicationService.class);

    private final RolePersistencePort rolePort;
    private final PermissionPersistencePort permissionPort;
    private final TransactionPort transactionPort;

    public RbacSeedApplicationService(
            RolePersistencePort rolePort,
            PermissionPersistencePort permissionPort,
            TransactionPort transactionPort) {
        this.rolePort = rolePort;
        this.permissionPort = permissionPort;
        this.transactionPort = transactionPort;
    }

    @Override
    public void seedDefaultRolesAndPermissions() {
        TransactionSupport.runInTransaction(transactionPort, () -> {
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
        });
    }

    private Permission getOrCreatePermission(String resource, String action, String description) {
        return permissionPort.findByResourceAndAction(resource, action)
                .orElseGet(() -> permissionPort.save(new Permission(null, resource, action, description)));
    }

    private void getOrCreateRole(RoleName name, String description, Set<Permission> permissions) {
        rolePort.findByName(name)
                .map(role -> {
                    role.getPermissions().addAll(permissions);
                    return rolePort.save(role);
                })
                .orElseGet(() -> rolePort.save(new Role(null, name, description, permissions)));
    }
}
