package com.searchjob.auth.entity;

import jakarta.persistence.*;

@Entity
@Table(
    name = "permissions",
    schema = "auth",
    uniqueConstraints = @UniqueConstraint(columnNames = {"resource", "action"})
)
public class Permission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String resource;

    @Column(nullable = false, length = 50)
    private String action;

    @Column(length = 255)
    private String description;

    public Permission() {}

    public Permission(Long id, String resource, String action, String description) {
        this.id = id;
        this.resource = resource;
        this.action = action;
        this.description = description;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private Long id;
        private String resource;
        private String action;
        private String description;

        public Builder id(Long id) { this.id = id; return this; }
        public Builder resource(String resource) { this.resource = resource; return this; }
        public Builder action(String action) { this.action = action; return this; }
        public Builder description(String description) { this.description = description; return this; }
        public Permission build() { return new Permission(id, resource, action, description); }
    }

    public String getPermissionString() {
        return resource + ":" + action;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getResource() { return resource; }
    public void setResource(String resource) { this.resource = resource; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
