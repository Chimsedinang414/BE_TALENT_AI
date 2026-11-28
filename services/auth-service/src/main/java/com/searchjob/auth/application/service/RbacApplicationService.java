package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.model.User;

import java.util.UUID;

/** Pure Java application service evaluating RBAC permissions against a user's roles. */
public class RbacApplicationService implements RbacUseCases {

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
            User user = userPort.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
            return user.hasPermission(resource, action);
        });
    }
}
