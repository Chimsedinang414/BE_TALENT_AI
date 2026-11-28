package com.searchjob.auth.domain.model;

import java.util.HashSet;
import java.util.Set;

/** Pure domain entity representing a platform RBAC role and its granted permissions. */
public class Role {

    private Long id;
    private RoleName name;
    private String description;
    private Set<Permission> permissions = new HashSet<>();

    public Role() {
    }

    public Role(Long id, RoleName name, String description, Set<Permission> permissions) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.permissions = permissions != null ? new HashSet<>(permissions) : new HashSet<>();
    }

    public boolean isAdmin() {
        return name == RoleName.ADMIN;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public RoleName getName() { return name; }
    public void setName(RoleName name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Set<Permission> getPermissions() { return permissions; }
    public void setPermissions(Set<Permission> permissions) {
        this.permissions = permissions != null ? permissions : new HashSet<>();
    }
}
