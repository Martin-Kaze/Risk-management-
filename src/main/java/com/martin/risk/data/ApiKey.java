package com.martin.risk.data;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

@Entity
public class ApiKey {
    @Id
    private String apiKey;

    private String organizationId;

    @Enumerated(EnumType.STRING)
    private Role role;

    protected ApiKey() {
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public Role getRole() {
        return role;
    }
}
