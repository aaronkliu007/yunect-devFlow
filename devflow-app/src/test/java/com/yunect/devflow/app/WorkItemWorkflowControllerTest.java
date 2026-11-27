package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemConflictException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WorkItemWorkflowControllerTest {
 @Test void exposesScopedRulesAndMapsFailuresWithoutLeakingDetails() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var rules=mock(WorkItemWorkflowPort.class);
  var mvc=MockMvcBuilders.standaloneSetup(new WorkItemWorkflowController(contexts,rules)).setControllerAdvice(new WorkItemHierarchyExceptionHandler()).build();
  String path="/api/v1/tenants/t/projects/p/work-item-workflows/TASK";var edge=new WorkItemWorkflowPort.Edge(WorkItemStatus.TODO,WorkItemStatus.IN_PROGRESS);
  when(rules.get(nullable(TrustedRequestContext.class),any(),eq(WorkItemType.TASK))).thenReturn(new WorkItemWorkflowPort.Snapshot(2,Set.of(edge)));
  mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.result.revision").value(2)).andExpect(jsonPath("$.result.edges[0].from").value("TODO"));
  var id=UUID.randomUUID();String body="{\"requestId\":\""+id+"\",\"expectedRevision\":2,\"edges\":[{\"from\":\"TODO\",\"to\":\"IN_PROGRESS\"}]}";
  when(rules.update(nullable(TrustedRequestContext.class),any(),eq(WorkItemType.TASK),eq(2L),eq(id),eq(Set.of(edge)))).thenThrow(new WorkItemConflictException());
  mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict()).andExpect(content().string(""));
  when(rules.history(nullable(TrustedRequestContext.class),any(),eq(WorkItemType.TASK),eq(50))).thenThrow(new ProjectAccessDeniedException("private"));
  mvc.perform(get(path+"/history")).andExpect(status().isForbidden()).andExpect(content().string(""));
  mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":2,\"edges\":[]}")).andExpect(status().isBadRequest());
 }
}
