package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.workitem.api.WorkItemStatusService;
import com.yunect.devflow.workitem.api.WorkItemPlanService;
import com.yunect.devflow.workitem.api.WorkItemDetailsService;
import com.yunect.devflow.workitem.api.WorkItemAssignmentService;
import com.yunect.devflow.workitem.api.WorkItemCommentService;
import com.yunect.devflow.workitem.api.WorkItemRequirementLinkService;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.api.RequirementManagementPort;
import com.yunect.devflow.requirement.api.RequirementLifecyclePort;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class TenantScopedWorkItemQueryServiceTest {
    @Test void acceptanceCriteriaHasAnExplicitTenantRoutedImplementation() {
        assertDoesNotThrow(() -> Class.forName("com.yunect.devflow.app.TenantScopedRequirementCriteria"));
    }
    @Test void explicitlyRoutesEveryQueryMethodIncludingInterfaceDefaults() throws Exception {
        for (var method : WorkItemQueryService.class.getMethods()) {
            assertNotNull(TenantScopedWorkItemQueryService.class.getDeclaredMethod(method.getName(), method.getParameterTypes()), method.getName());
        }
    }
    @Test void explicitlyRoutesStatusPlanAndDetailMethodsIncludingDefaults() throws Exception {
        for (var type : new Class<?>[]{WorkItemStatusService.class, WorkItemPlanService.class, WorkItemDetailsService.class, WorkItemAssignmentService.class, WorkItemCommentService.class, WorkItemRequirementLinkService.class}) {
            for (var method : type.getMethods()) {
                assertNotNull(TenantScopedWorkItemCommandService.class.getDeclaredMethod(method.getName(), method.getParameterTypes()), method.getName());
            }
        }
    }
    @Test void explicitlyRoutesEveryRequirementReadMethodIncludingDefaults() throws Exception {
        for (var method : RequirementManagementPort.class.getMethods()) {
            assertNotNull(TenantScopedRequirementService.class.getDeclaredMethod(method.getName(), method.getParameterTypes()), method.getName());
        }
    }
    @Test void explicitlyRoutesEveryRequirementLifecycleMethod() throws Exception {
        for (var method : RequirementLifecyclePort.class.getMethods()) {
            assertNotNull(TenantScopedRequirementLifecycle.class.getDeclaredMethod(method.getName(), method.getParameterTypes()), method.getName());
        }
    }
    @Test void rejectsMissingSourcesAndCrossTenantWithoutFallback() {
        var tenant = new TenantId("a");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "alice", true), tenant, "request");
        var service = new TenantScopedWorkItemQueryService(new TenantModuleDataSources(Map.of()),
                (context, project, action) -> { throw new AssertionError("missing source must not use project access"); });
        assertThrows(IllegalStateException.class, () -> service.list(actor, new ProjectRef(tenant, "project")));
        assertThrows(TenantAccessDeniedException.class, () -> service.list(actor, new ProjectRef(new TenantId("other"), "project")));
        assertThrows(TenantAccessDeniedException.class, () -> service.list(null, new ProjectRef(tenant, "project")));
    }
}
