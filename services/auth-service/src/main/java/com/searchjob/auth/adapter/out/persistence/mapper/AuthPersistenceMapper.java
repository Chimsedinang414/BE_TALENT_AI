package com.searchjob.auth.adapter.out.persistence.mapper;

import com.searchjob.auth.adapter.out.persistence.entity.PasswordResetTokenJpaEntity;
import com.searchjob.auth.adapter.out.persistence.entity.PermissionJpaEntity;
import com.searchjob.auth.adapter.out.persistence.entity.RefreshTokenJpaEntity;
import com.searchjob.auth.adapter.out.persistence.entity.RoleJpaEntity;
import com.searchjob.auth.adapter.out.persistence.entity.SocialAccountJpaEntity;
import com.searchjob.auth.adapter.out.persistence.entity.UserJpaEntity;
import com.searchjob.auth.domain.model.PasswordResetToken;
import com.searchjob.auth.domain.model.Permission;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.SocialAccount;
import com.searchjob.auth.domain.model.User;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Bidirectional mapper isolating pure domain models from JPA entities. */
@Component
public class AuthPersistenceMapper {

    public Permission toDomain(PermissionJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return new Permission(entity.getId(), entity.getResource(), entity.getAction(), entity.getDescription());
    }

    public PermissionJpaEntity toEntity(Permission domain) {
        if (domain == null) {
            return null;
        }
        PermissionJpaEntity entity = new PermissionJpaEntity();
        entity.setId(domain.getId());
        entity.setResource(domain.getResource());
        entity.setAction(domain.getAction());
        entity.setDescription(domain.getDescription());
        return entity;
    }

    public Role toDomain(RoleJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        Set<Permission> permissions = entity.getPermissions() != null
                ? entity.getPermissions().stream().map(this::toDomain).collect(Collectors.toSet())
                : new HashSet<>();
        return new Role(entity.getId(), entity.getName(), entity.getDescription(), permissions);
    }

    public RoleJpaEntity toEntity(Role domain) {
        if (domain == null) {
            return null;
        }
        RoleJpaEntity entity = new RoleJpaEntity();
        entity.setId(domain.getId());
        entity.setName(domain.getName());
        entity.setDescription(domain.getDescription());
        Set<PermissionJpaEntity> permissions = domain.getPermissions() != null
                ? domain.getPermissions().stream().map(this::toEntity).collect(Collectors.toSet())
                : new HashSet<>();
        entity.setPermissions(permissions);
        return entity;
    }

    public User toDomain(UserJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        Set<Role> roles = entity.getRoles() != null
                ? entity.getRoles().stream().map(this::toDomain).collect(Collectors.toSet())
                : new HashSet<>();
        User user = new User(
                entity.getId(),
                entity.getEmail(),
                entity.getPasswordHash(),
                entity.getDisplayName(),
                entity.getAvatarUrl(),
                entity.getPhone(),
                entity.getAddress(),
                entity.getStatus(),
                entity.isEmailVerified(),
                roles,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
        user.setLockedAt(entity.getLockedAt());
        user.setLockedReason(entity.getLockedReason());
        user.setLockedBy(entity.getLockedBy());
        user.setTokensValidAfter(entity.getTokensValidAfter());
        user.setVersion(entity.getVersion());
        return user;
    }

    public UserJpaEntity toEntity(User domain) {
        if (domain == null) {
            return null;
        }
        UserJpaEntity entity = new UserJpaEntity();
        entity.setId(domain.getId());
        entity.setEmail(domain.getEmail());
        entity.setPasswordHash(domain.getPasswordHash());
        entity.setDisplayName(domain.getDisplayName());
        entity.setAvatarUrl(domain.getAvatarUrl());
        entity.setPhone(domain.getPhone());
        entity.setAddress(domain.getAddress());
        entity.setStatus(domain.getStatus());
        entity.setEmailVerified(domain.isEmailVerified());
        Set<RoleJpaEntity> roles = domain.getRoles() != null
                ? domain.getRoles().stream().map(this::toEntity).collect(Collectors.toSet())
                : new HashSet<>();
        entity.setRoles(roles);
        entity.setLockedAt(domain.getLockedAt());
        entity.setLockedReason(domain.getLockedReason());
        entity.setLockedBy(domain.getLockedBy());
        entity.setTokensValidAfter(domain.getTokensValidAfter());
        entity.setVersion(domain.getVersion());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public RefreshToken toDomain(RefreshTokenJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return new RefreshToken(
                entity.getId(),
                entity.getUser().getId(),
                entity.getTokenHash(),
                entity.getExpiresAt(),
                entity.getRevokedAt(),
                entity.getCreatedAt()
        );
    }

    public RefreshTokenJpaEntity toEntity(RefreshToken domain, UserJpaEntity userRef) {
        if (domain == null) {
            return null;
        }
        RefreshTokenJpaEntity entity = new RefreshTokenJpaEntity();
        entity.setId(domain.getId());
        entity.setUser(userRef);
        entity.setTokenHash(domain.getTokenHash());
        entity.setExpiresAt(domain.getExpiresAt());
        entity.setRevokedAt(domain.getRevokedAt());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    public PasswordResetToken toDomain(PasswordResetTokenJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return new PasswordResetToken(
                entity.getId(),
                entity.getUser().getId(),
                entity.getTokenHash(),
                entity.getExpiresAt(),
                entity.getUsedAt(),
                entity.getCreatedAt()
        );
    }

    public PasswordResetTokenJpaEntity toEntity(PasswordResetToken domain, UserJpaEntity userRef) {
        if (domain == null) {
            return null;
        }
        PasswordResetTokenJpaEntity entity = new PasswordResetTokenJpaEntity();
        entity.setId(domain.getId());
        entity.setUser(userRef);
        entity.setTokenHash(domain.getTokenHash());
        entity.setExpiresAt(domain.getExpiresAt());
        entity.setUsedAt(domain.getUsedAt());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    public SocialAccount toDomain(SocialAccountJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return new SocialAccount(
                entity.getId(),
                entity.getUser().getId(),
                entity.getProvider(),
                entity.getProviderUserId(),
                entity.getCreatedAt()
        );
    }

    public SocialAccountJpaEntity toEntity(SocialAccount domain, UserJpaEntity userRef) {
        if (domain == null) {
            return null;
        }
        SocialAccountJpaEntity entity = new SocialAccountJpaEntity();
        entity.setId(domain.getId());
        entity.setUser(userRef);
        entity.setProvider(domain.getProvider());
        entity.setProviderUserId(domain.getProviderUserId());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }
}
