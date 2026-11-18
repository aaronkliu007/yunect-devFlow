package com.yunect.devflow.security.oidc;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.Objects;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.yunect.foundation.oidc.OidcPrincipal;

/** Only call after the Foundation resource-server chain has validated the token. */
public final class OidcContextFactory {
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    public OidcContextFactory(TenantRegistryPort tenants, TenantMembershipPort memberships) {
        this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships);
    }
    public TrustedRequestContext create(JwtAuthenticationToken authentication, TenantId requestedTenant, String requestId) {
        if (authentication == null || !authentication.isAuthenticated() || requestedTenant == null)
            throw new TenantAccessDeniedException("authenticated subject and tenant are required");
        var identity = OidcPrincipal.fromJwt(authentication.getToken());
        var subject = new SubjectRef(identity.issuer().toString(), identity.subjectId(), true);
        var tenant = tenants.findById(requestedTenant).orElseThrow(() -> new TenantAccessDeniedException("tenant not available"));
        if (!requestedTenant.equals(tenant.id()) || tenant.status() != TenantStatus.ACTIVE || !memberships.isAllowed(subject, requestedTenant))
            throw new TenantAccessDeniedException("tenant access denied");
        return new TrustedRequestContext(subject, requestedTenant, requestId);
    }
}
