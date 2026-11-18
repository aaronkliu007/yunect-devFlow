package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** A guest context is valid only when the specific project currently permits VIEW. */
public final class ProjectContextFactory {
    private final OidcContextFactory identities;
    private final ProjectGuestAccessPort guests;
    public ProjectContextFactory(OidcContextFactory identities, ProjectGuestAccessPort guests) {
        this.identities = Objects.requireNonNull(identities); this.guests = Objects.requireNonNull(guests);
    }
    public TrustedRequestContext forProject(JwtAuthenticationToken auth, ProjectRef project) {
        String requestId = UUID.randomUUID().toString();
        try { return identities.create(auth, project.tenantId(), requestId); }
        catch (TenantAccessDeniedException denied) {
            var subject = identities.authenticatedSubject(auth);
            if (!guests.allows(subject, project, ProjectAction.VIEW)) throw denied;
            return new TrustedRequestContext(subject, project.tenantId(), requestId);
        }
    }
}
