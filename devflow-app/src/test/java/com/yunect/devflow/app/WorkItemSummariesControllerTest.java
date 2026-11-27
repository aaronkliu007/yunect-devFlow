package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkItemSummariesControllerTest {
 @Test void returnsOnlyAuthorizedRequestedItemCodes(){
  var contexts=mock(ProjectContextFactory.class);var queries=mock(WorkItemQueryService.class);var auth=mock(JwtAuthenticationToken.class);
  var project=new ProjectRef(new TenantId("t"),"p");var context=mock(TrustedRequestContext.class);var id=UUID.randomUUID();var other=UUID.randomUUID();
  when(contexts.forProject(auth,project)).thenReturn(context);
  var view=new WorkItemView(new WorkItemId(id),project,"修复登录",WorkItemStatus.TODO,1,null,null,WorkItemType.DEFECT);
  when(queries.batchWithPlans(context,project,List.of(id))).thenReturn(Map.of(id,new PlannedWorkItemPage.Entry(view,WorkItemPriority.NORMAL,null,null),other,new PlannedWorkItemPage.Entry(view,WorkItemPriority.NORMAL,null,null)));
  when(queries.publicNumbers(context,project,List.of(id))).thenReturn(Map.of(id,123L,other,456L));
  var controller=new WorkItemController(contexts,null,queries,null,null,null,null,null);
  var json=new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(controller.summaries(auth,"t","p",List.of(id)));
  assertEquals("BUG-00123",json.path("result").path(id.toString()).path("code").asText());assertFalse(json.path("result").has(other.toString()));
  when(queries.publicNumbers(context,project,List.of(id))).thenThrow(new SecurityException());
  assertThrows(SecurityException.class,()->controller.summaries(auth,"t","p",List.of(id)));
 }
}
