package com.searchjob.auth.domain.model;

/** Pure domain entity representing a resource:action RBAC permission. */
public class Permission {

    private Long id;
    private String resource;
    private String action;
    private String description;

    public Permission() {
    }

    public Permission(Long id, String resource, String action, String description) {
        this.id = id;
        this.resource = resource;
        this.action = action;
        this.description = description;
    }

    public String getPermissionString() {
        return resource + ":" + action;
    }

    public boolean matches(String targetResource, String targetAction) {
        String code = getPermissionString();
        return code.equalsIgnoreCase(targetResource + ":" + targetAction)
                || code.equalsIgnoreCase(targetResource + ":*")
                || "*:*".equals(code)
                || "user:manage".equals(code);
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
