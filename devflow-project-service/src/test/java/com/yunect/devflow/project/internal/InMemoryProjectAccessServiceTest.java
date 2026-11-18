package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryProjectAccessServiceTest {

    private final TenantBoundaryGuard tenantGuard = new TenantBoundaryGuard();
    private final InMemoryProjectAccessService service = new InMemoryProjectAccessService(tenantGuard);
    private final SubjectRef subject = new SubjectRef("https://identity.internal", "user-1001", true);

    @Test
    void revokedGrantIsRejectedImmediately() {
        var project = project("rd-center-a", "project-100");
        service.grant(subject, project, Set.of(ProjectAction.VIEW));
        service.revoke(subject, project);
        assertThatThrownBy(() -> service.requireAccess(context("rd-center-a"), project, ProjectAction.VIEW))
                .isInstanceOf(ProjectAccessDeniedException.class);
    }

    @Test
    void permitsOnlyExplicitlyGrantedAction() {
        var project = project("rd-center-a", "project-100");
        service.grant(subject, project, Set.of(ProjectAction.VIEW));

        assertThatCode(() -> service.requireAccess(context("rd-center-a"), project, ProjectAction.VIEW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> service.requireAccess(
                        context("rd-center-a"), project, ProjectAction.CREATE_WORK_ITEM))
                .isInstanceOf(ProjectAccessDeniedException.class)
                .hasMessageContaining("CREATE_WORK_ITEM");
    }

    @Test
    void isolatesSameLocalProjectIdentifierAcrossTenants() {
        var tenantAProject = project("rd-center-a", "project-100");
        var tenantBProject = project("rd-center-b", "project-100");
        service.grant(subject, tenantAProject, Set.of(ProjectAction.CREATE_WORK_ITEM));

        assertThatThrownBy(() -> service.requireAccess(
                        context("rd-center-b"), tenantBProject, ProjectAction.CREATE_WORK_ITEM))
                .isInstanceOf(ProjectAccessDeniedException.class)
                .hasMessageContaining("project-100");
    }

    @Test
    void rejectsContextFromDifferentTenantBeforeCheckingGrant() {
        var project = project("rd-center-a", "project-100");
        service.grant(subject, project, Set.of(ProjectAction.VIEW));

        assertThatThrownBy(() -> service.requireAccess(context("rd-center-b"), project, ProjectAction.VIEW))
                .hasMessageContaining("tenant mismatch");
    }

    private TrustedRequestContext context(String tenantId) {
        return new TrustedRequestContext(subject, new TenantId(tenantId), "request-001");
    }

    private static ProjectRef project(String tenantId, String localId) {
        return new ProjectRef(new TenantId(tenantId), localId);
    }
}

