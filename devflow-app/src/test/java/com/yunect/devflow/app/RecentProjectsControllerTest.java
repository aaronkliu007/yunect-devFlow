package com.yunect.devflow.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunect.devflow.personal.api.RecentProjectsPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecentProjectsControllerTest {
 @Test void removesOnlyTheAuthenticatedUsersRecentRecord(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var projects=mock(ProjectDirectoryPort.class);var recent=mock(RecentProjectsPort.class);var auth=mock(JwtAuthenticationToken.class);var user=new SubjectRef("iss","alice",true);when(ids.authenticatedSubject(auth)).thenReturn(user);
  var controller=new RecentProjectsController(ids,contexts,projects,recent);controller.remove(auth,"t","p");verify(recent).remove(user,"t","p");verifyNoInteractions(contexts,projects);
 }
 @Test void filtersRevokedProjectsAndNeverRecordsUnauthorizedVisits(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var projects=mock(ProjectDirectoryPort.class);var recent=mock(RecentProjectsPort.class);var auth=mock(JwtAuthenticationToken.class);var user=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var context=new TrustedRequestContext(user,tenant,"r");var allowed=new ProjectRef(tenant,"allowed");var denied=new ProjectRef(tenant,"denied");var unavailable=new ProjectRef(tenant,"unavailable");when(ids.authenticatedSubject(auth)).thenReturn(user);when(recent.list(user)).thenReturn(List.of(new RecentProjectsPort.ProjectKey("t","allowed"),new RecentProjectsPort.ProjectKey("t","denied"),new RecentProjectsPort.ProjectKey("t","unavailable")));when(contexts.forProject(auth,allowed)).thenReturn(context);when(contexts.forProject(auth,denied)).thenThrow(new ProjectAccessDeniedException("revoked"));when(contexts.forProject(auth,unavailable)).thenThrow(new IllegalStateException("unavailable"));when(projects.get(context,allowed)).thenReturn(new ProjectSummary(allowed,"项目"));
  var controller=new RecentProjectsController(ids,contexts,projects,recent);var result=new ObjectMapper().valueToTree(controller.list(auth));assertEquals(1,result.path("result").path("items").size());assertEquals("项目",result.path("result").path("items").get(0).path("name").asText());assertTrue(result.path("result").path("incomplete").asBoolean());assertThrows(ProjectAccessDeniedException.class,()->controller.visit(auth,new RecentProjectsController.Input("t","denied")));verify(recent,never()).visit(user,"t","denied");controller.visit(auth,new RecentProjectsController.Input("t","allowed"));verify(recent).visit(user,"t","allowed");
 }
 @Test void rechecksAccessAfterReadingAllRecentProjects(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var projects=mock(ProjectDirectoryPort.class);var recent=mock(RecentProjectsPort.class);var auth=mock(JwtAuthenticationToken.class);var user=new SubjectRef("iss","alice",true);var tenant=new TenantId("t");var context=new TrustedRequestContext(user,tenant,"r");var revoked=new ProjectRef(tenant,"revoked");var unavailable=new ProjectRef(tenant,"unavailable");var allowed=new ProjectRef(tenant,"allowed");
  when(ids.authenticatedSubject(auth)).thenReturn(user);when(recent.list(user)).thenReturn(List.of(new RecentProjectsPort.ProjectKey("t","revoked"),new RecentProjectsPort.ProjectKey("t","unavailable"),new RecentProjectsPort.ProjectKey("t","allowed")));
  when(contexts.forProject(auth,revoked)).thenReturn(context).thenThrow(new ProjectAccessDeniedException("revoked"));when(contexts.forProject(auth,unavailable)).thenReturn(context).thenThrow(new IllegalStateException("unavailable"));when(contexts.forProject(auth,allowed)).thenReturn(context);
  when(projects.get(context,revoked)).thenReturn(new ProjectSummary(revoked,"secret"));when(projects.get(context,unavailable)).thenReturn(new ProjectSummary(unavailable,"unknown"));when(projects.get(context,allowed)).thenReturn(new ProjectSummary(allowed,"old name"),new ProjectSummary(allowed,"new name"));
  var result=new ObjectMapper().valueToTree(new RecentProjectsController(ids,contexts,projects,recent).list(auth));assertEquals(1,result.path("result").path("items").size());assertEquals("new name",result.path("result").path("items").get(0).path("name").asText());assertTrue(result.path("result").path("incomplete").asBoolean());
 }
}
