package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WorkItemDiscussionAccessControllerTest {
    @Test void requiresWorkItemVisibilityAndReportsOnlyOwnUpdatePermission() throws Exception {
        var contexts=mock(ProjectContextFactory.class);var workItems=mock(WorkItemQueryService.class);var permissions=mock(ProjectAccessPort.class);
        var controller=new WorkItemDiscussionAccessController(contexts,workItems,permissions);
        var mvc=MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new WorkItemExceptionHandler()).build();
        var auth=mock(JwtAuthenticationToken.class);var tenant=new TenantId("tenant");var project=new ProjectRef(tenant,"project");
        var actor=new TrustedRequestContext(new SubjectRef("https://id.test","alice",true),tenant,"request");var id=UUID.randomUUID();
        when(contexts.forProject(same(auth),eq(project))).thenReturn(actor);
        when(workItems.get(eq(actor),eq(project),eq(new WorkItemId(id)))).thenReturn(mock(WorkItemView.class));
        String path="/api/v1/tenants/tenant/projects/project/work-items/"+id+"/discussion-access";
        mvc.perform(get(path).principal(auth)).andExpect(status().isOk()).andExpect(jsonPath("$.canRead").value(true)).andExpect(jsonPath("$.canLink").value(true)).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
        verify(permissions).requireAccess(actor,project,ProjectAction.VIEW);
        verify(permissions).requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        doThrow(new ProjectAccessDeniedException("denied")).when(permissions).requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);
        mvc.perform(get(path).principal(auth)).andExpect(status().isOk()).andExpect(jsonPath("$.canRead").value(true)).andExpect(jsonPath("$.canLink").value(false));
        when(workItems.get(eq(actor),eq(project),eq(new WorkItemId(id)))).thenThrow(new ProjectAccessDeniedException("denied"));
        mvc.perform(get(path).principal(auth)).andExpect(status().isForbidden()).andExpect(content().string(""));
    }
}
