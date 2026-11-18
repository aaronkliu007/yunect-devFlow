package com.yunect.devflow.security.oidc;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class OidcContextFactoryTest {
    private final TenantId tenant = new TenantId("tenant-a");
    private final Jwt jwt = new Jwt("token", Instant.now(), Instant.now().plusSeconds(120), Map.of("alg", "RS256"),
            Map.of("sub", "alice", "iss", "https://identity.example", "aud", List.of("devflow"), "client_id", "client", "tenant_id", "other"));
    private final JwtAuthenticationToken authenticated = new JwtAuthenticationToken(jwt, List.of());
    private final TenantRegistryPort activeTenant = id -> Optional.of(new TenantRecord(id, "A", TenantStatus.ACTIVE, Instant.EPOCH, Instant.EPOCH));

    @Test void createsContextOnlyForActiveMembership() {
        var factory = new OidcContextFactory(activeTenant, (subject, id) -> subject.subject().equals("alice") && id.equals(tenant));
        var result = factory.create(authenticated, tenant, "request-1");
        assertEquals(tenant, result.tenantId());
        assertEquals("alice", result.subject().subject());
    }
    @Test void rejectsInactiveTenantAndNonMember() {
        var suspended = new OidcContextFactory(id -> Optional.of(new TenantRecord(id, "A", TenantStatus.SUSPENDED, Instant.EPOCH, Instant.EPOCH)), (subject, id) -> true);
        assertThrows(TenantAccessDeniedException.class, () -> suspended.create(authenticated, tenant, "req"));
        var notMember = new OidcContextFactory(activeTenant, (subject, id) -> false);
        assertThrows(TenantAccessDeniedException.class, () -> notMember.create(authenticated, tenant, "req"));
    }
    @Test void rejectsUnauthenticatedToken() {
        var token = new JwtAuthenticationToken(jwt);
        assertThrows(TenantAccessDeniedException.class, () -> new OidcContextFactory(activeTenant, (subject, id) -> true).create(token, tenant, "req"));
    }
}
