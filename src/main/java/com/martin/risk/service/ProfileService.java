package com.martin.risk.service;

import com.martin.risk.api.ProfileRequest;
import com.martin.risk.api.ProfileView;
import com.martin.risk.data.ApiKey;
import com.martin.risk.data.Organization;
import com.martin.risk.data.OrganizationRepository;
import com.martin.risk.data.Role;
import com.martin.risk.engine.RiskProfile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {
    private final AccessService access;
    private final OrganizationRepository organizations;

    public ProfileService(AccessService access, OrganizationRepository organizations) {
        this.access = access;
        this.organizations = organizations;
    }

    @Transactional
    public ProfileView update(String apiKey, ProfileRequest request) {
        ApiKey key = access.authenticate(apiKey);
        access.requireRole(key, Role.ADMIN);
        // organization comes only from the key, never from the request
        Organization org = organizations.findById(key.getOrganizationId()).orElseThrow(UnauthorizedException::new);

        // RiskProfile constructor checks review < block (throws IllegalArgumentException -> 400)
        RiskProfile checked = new RiskProfile(RiskProfile.DEFAULT_POINTS, request.reviewThreshold(), request.blockThreshold());
        org.changeThresholds(checked.reviewThreshold(), checked.blockThreshold());
        return ProfileView.from(org);
    }
}
