package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;

class ProjectContextFactoryTest {
    @Test void acceptedGuestCanEnterOnlyTheInvitedProjectNotTheTenant() {
        var tenant = new TenantId("owner"); var project = new ProjectRef(tenant, "allowed");
        TenantRegistryPort registry = id -> Optional.of(new TenantRecord(id, "中心", TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));
        TenantMembershipPort members = (subject, id) -> false;
        var oidc = new OidcContextFactory(registry, members);
        ProjectGuestAccessPort guests = (subject, candidate, action) -> subject.subject().equals("bob") && candidate.equals(project) && action == ProjectAction.VIEW;
        var factory = new DevFlowCoreConfiguration().projectContextFactory(oidc, guests);
        var jwt = Jwt.withTokenValue("test").header("alg", "RS256").issuer("https://identity.example.test")
                .subject("bob").audience(List.of("devflow")).claim("client_id", "client").build();
        var auth = new JwtAuthenticationToken(jwt, List.of());
        assertThrows(TenantAccessDeniedException.class, () -> oidc.create(auth, tenant, "r"));
        assertEquals("bob", factory.forProject(auth, project).subject().subject());
        assertThrows(TenantAccessDeniedException.class, () -> factory.forProject(auth, new ProjectRef(tenant, "other")));
    }
}
