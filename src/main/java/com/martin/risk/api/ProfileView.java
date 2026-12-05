package com.martin.risk.api;

import com.martin.risk.data.Organization;

public record ProfileView(String organizationId, int reviewThreshold, int blockThreshold) {

    public static ProfileView from(Organization org) {
        return new ProfileView(org.getId(), org.getReviewThreshold(), org.getBlockThreshold());
    }
}
