package com.yunect.devflow.app;
import com.yunect.devflow.personal.api.*;
import com.yunect.devflow.personal.api.PersonalSavedViewsPort.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonalSavedViewsControllerTest {
 @Test void checksIterationBelongsToTheSelectedProjectBeforeSaving(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var projects=mock(ProjectDirectoryPort.class);var views=mock(PersonalSavedViewsPort.class);var iterations=mock(ProjectIterationService.class);var auth=mock(JwtAuthenticationToken.class);var user=new SubjectRef("iss","alice",true);var ref=new ProjectRef(new TenantId("t"),"p");var context=new TrustedRequestContext(user,ref.tenantId(),"r");var iteration=UUID.randomUUID();when(ids.authenticatedSubject(auth)).thenReturn(user);when(contexts.forProject(auth,ref)).thenReturn(context);when(iterations.get(context,ref,iteration)).thenThrow(new ProjectIterationConflictException());var controller=new PersonalSavedViewsController(ids,contexts,projects,views,iterations);var view=new View(UUID.randomUUID(),"迭代",new Filters("all","t","p","ALL","ALL","all","original","",iteration));assertThrows(ProjectIterationConflictException.class,()->controller.put(auth,new PersonalSavedViewsController.PutInput(0,UUID.randomUUID(),view)));verifyNoInteractions(views);
 }
 @Test void suppressesRevokedProjectsAndReportsUnexpectedFailures(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var projects=mock(ProjectDirectoryPort.class);var views=mock(PersonalSavedViewsPort.class);var auth=mock(JwtAuthenticationToken.class);var user=new SubjectRef("iss","alice",true);var visible=new ProjectRef(new TenantId("t"),"visible");var denied=new ProjectRef(new TenantId("t"),"denied");var broken=new ProjectRef(new TenantId("t"),"broken");var filters=new Filters("all",null,null,"ALL","ALL","all","original","");var list=List.of(new View(UUID.randomUUID(),"全部",filters),new View(UUID.randomUUID(),"可见",new Filters("all","t","visible","ALL","ALL","all","original","")),new View(UUID.randomUUID(),"已撤权",new Filters("all","t","denied","ALL","ALL","all","original","")),new View(UUID.randomUUID(),"未知",new Filters("all","t","broken","ALL","ALL","all","original","")));when(ids.authenticatedSubject(auth)).thenReturn(user);when(views.list(user)).thenReturn(new Snapshot(3,list));when(contexts.forProject(auth,denied)).thenThrow(new SecurityException());when(contexts.forProject(auth,broken)).thenThrow(new IllegalStateException());var controller=new PersonalSavedViewsController(ids,contexts,projects,views,mock(ProjectIterationService.class));var result=controller.collect(auth);assertEquals(3,result.revision());assertEquals(List.of("全部","可见"),result.items().stream().map(View::name).toList());assertTrue(result.incomplete());
 }
 @Test void rejectsWritesForRevokedProject(){
  var ids=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var projects=mock(ProjectDirectoryPort.class);var views=mock(PersonalSavedViewsPort.class);var auth=mock(JwtAuthenticationToken.class);var user=new SubjectRef("iss","alice",true);var ref=new ProjectRef(new TenantId("t"),"p");when(ids.authenticatedSubject(auth)).thenReturn(user);when(contexts.forProject(auth,ref)).thenThrow(new SecurityException());var view=new View(UUID.randomUUID(),"我的项目",new Filters("all","t","p","ALL","ALL","all","original",""));var controller=new PersonalSavedViewsController(ids,contexts,projects,views,mock(ProjectIterationService.class));var request=new PersonalSavedViewsController.PutInput(0,UUID.randomUUID(),view);assertThrows(SecurityException.class,()->controller.put(auth,request));verifyNoInteractions(views);
 }
}
