package com.martin.risk.service;

import com.martin.risk.data.ApiKey;
import com.martin.risk.data.ApiKeyRepository;
import com.martin.risk.data.Role;
import org.springframework.stereotype.Service;

// One place for access checks: who is calling (API key -> organization + role) and what the role may do.
@Service
public class AccessService {
    private final ApiKeyRepository apiKeys;

    public AccessService(ApiKeyRepository apiKeys) {
        this.apiKeys = apiKeys;
    }

    public ApiKey authenticate(String apiKey) {
        if (apiKey == null) {
            throw new UnauthorizedException();
        }
        return apiKeys.findById(apiKey).orElseThrow(UnauthorizedException::new);
    }

    public void requireRole(ApiKey key, Role role) {
        if (key.getRole() != role) {
            throw new ForbiddenException();
        }
    }
}
