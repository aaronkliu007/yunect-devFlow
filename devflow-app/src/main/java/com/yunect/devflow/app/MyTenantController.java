package com.yunect.devflow.app;

import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantChoices;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my")
@ConditionalOnProperty(prefix = "devflow.project.api", name = "enabled", havingValue = "true")
public final class MyTenantController {
    private final OidcContextFactory identities; private final TenantMembershipDirectoryPort memberships;
    public MyTenantController(OidcContextFactory identities, TenantMembershipDirectoryPort memberships) { this.identities = identities; this.memberships = memberships; }
    @GetMapping("/tenants") public ApiResponse<TenantChoices> tenants(JwtAuthenticationToken auth) {
        return ApiResponse.success(memberships.choices(identities.authenticatedSubject(auth)));
    }
}
