package com.yunect.devflow.security.api;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantBoundaryGuardTest {

    private final TenantBoundaryGuard guard = new TenantBoundaryGuard();
    private final TenantId tenantA = new TenantId("rd-center-a");

    @Test
    void rejectsMissingTrustedContext() {
        assertThatThrownBy(() -> guard.requireTenant(null, tenantA))
                .isInstanceOf(TenantAccessDeniedException.class)
                .hasMessageContaining("trusted context");
    }

    @Test
    void rejectsInactiveSubject() {
        var context = context(tenantA, false);

        assertThatThrownBy(() -> guard.requireTenant(context, tenantA))
                .isInstanceOf(TenantAccessDeniedException.class)
                .hasMessageContaining("inactive");
    }

    @Test
    void rejectsResourceFromAnotherTenant() {
        var context = context(tenantA, true);

        assertThatThrownBy(() -> guard.requireTenant(context, new TenantId("rd-center-b")))
                .isInstanceOf(TenantAccessDeniedException.class)
                .hasMessageContaining("tenant mismatch")
                .hasMessageContaining("rd-center-a")
                .hasMessageContaining("rd-center-b");
    }

    @Test
    void returnsValidatedContextForMatchingActiveTenant() {
        var context = context(tenantA, true);

        assertThat(guard.requireTenant(context, tenantA)).isSameAs(context);
    }

    @Test
    void rejectsBlankTenantAndSubjectIdentifiers() {
        assertThatThrownBy(() -> new TenantId(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SubjectRef("issuer", " ", true)).isInstanceOf(IllegalArgumentException.class);
    }

    private static TrustedRequestContext context(TenantId tenantId, boolean active) {
        return new TrustedRequestContext(
                new SubjectRef("https://identity.internal", "user-1001", active),
                tenantId,
                "request-001");
    }
}

