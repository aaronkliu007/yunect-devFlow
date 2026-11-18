package com.yunect.devflow.workitem.internal;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.CreateWorkItemCommand;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryWorkItemCommandServiceTest {

    private final SubjectRef subject = new SubjectRef("https://identity.internal", "user-1001", true);
    private final InMemoryProjectAccessService projectAccess =
            new InMemoryProjectAccessService(new TenantBoundaryGuard());
    private final InMemoryWorkItemCommandService service = new InMemoryWorkItemCommandService(projectAccess);

    @Test
    void createsWorkItemThroughProjectPublicAuthorizationPort() {
        var project = project("rd-center-a", "project-100");
        projectAccess.grant(subject, project, Set.of(ProjectAction.CREATE_WORK_ITEM));

        var created = service.create(
                context("rd-center-a"),
                new CreateWorkItemCommand(project, "实现租户隔离验证"));

        assertThat(created.id()).isNotNull();
        assertThat(created.project()).isEqualTo(project);
        assertThat(created.title()).isEqualTo("实现租户隔离验证");
    }

    @Test
    void refusesCreationWhenProjectGrantIsMissing() {
        var project = project("rd-center-a", "project-100");

        assertThatThrownBy(() -> service.create(
                        context("rd-center-a"),
                        new CreateWorkItemCommand(project, "不应被创建")))
                .isInstanceOf(ProjectAccessDeniedException.class);
    }

    @Test
    void doesNotReuseGrantForSameLocalProjectIdentifierInAnotherTenant() {
        var tenantAProject = project("rd-center-a", "project-100");
        var tenantBProject = project("rd-center-b", "project-100");
        projectAccess.grant(subject, tenantAProject, Set.of(ProjectAction.CREATE_WORK_ITEM));

        assertThatThrownBy(() -> service.create(
                        context("rd-center-b"),
                        new CreateWorkItemCommand(tenantBProject, "跨租户任务")))
                .isInstanceOf(ProjectAccessDeniedException.class);
    }

    private TrustedRequestContext context(String tenantId) {
        return new TrustedRequestContext(subject, new TenantId(tenantId), "request-001");
    }

    private static ProjectRef project(String tenantId, String localId) {
        return new ProjectRef(new TenantId(tenantId), localId);
    }
}

