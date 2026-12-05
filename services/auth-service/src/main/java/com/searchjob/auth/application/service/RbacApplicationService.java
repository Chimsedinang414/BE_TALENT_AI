package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.model.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/** Pure Java application service evaluating RBAC permissions against a user's roles. */
public class RbacApplicationService implements RbacUseCases {

    private static final Logger log = LoggerFactory.getLogger(RbacApplicationService.class);

    private final UserPersistencePort userPort;
    private final TransactionPort transactionPort;

    public RbacApplicationService(UserPersistencePort userPort, TransactionPort transactionPort) {
        this.userPort = userPort;
        this.transactionPort = transactionPort;
    }

    public RbacApplicationService(UserPersistencePort userPort) {
        this(userPort, null);
    }

    @Override
    public boolean checkPermission(UUID userId, String resource, String action) {
        return TransactionSupport.inReadOnlyTransaction(transactionPort, () -> {
            User user = userPort.findById(userId).orElse(null);
            if (user == null) {
                log.warn("[AuthzAudit] permission-check userId={} resource={} action={} allowed=false reason=USER_NOT_FOUND",
                        userId, resource, action);
                throw new ResourceNotFoundException("User not found with id: " + userId);
            }
            boolean allowed = user.hasPermission(resource, action);
            log.info("[AuthzAudit] permission-check userId={} resource={} action={} allowed={}",
                    userId, resource, action, allowed);
            return allowed;
        });
    }
}
