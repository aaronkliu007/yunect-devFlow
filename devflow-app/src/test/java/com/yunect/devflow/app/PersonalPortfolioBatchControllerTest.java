package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalPortfolioBatchControllerTest {
 @Test void projectValidationReportsRevocationAndFailsOnUnknownErrors(){
  var portfolio=mock(PersonalPortfolioController.class);var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var auth=mock(JwtAuthenticationToken.class);
  var tenant=new TenantId("t");var actor=new SubjectRef("issuer","alice",true);var context=new TrustedRequestContext(actor,tenant,"test");var allowed=new ProjectRef(tenant,"allowed");var revoked=new ProjectRef(tenant,"revoked");
  when(identities.authenticatedSubject(auth)).thenReturn(actor);when(contexts.forProject(auth,allowed)).thenReturn(context);when(contexts.forProject(auth,revoked)).thenThrow(new ProjectAccessDeniedException("revoked"));when(projects.get(context,allowed)).thenReturn(new ProjectSummary(allowed,"项目"));
  var controller=new PersonalPortfolioBatchController(portfolio,identities,contexts,memberships,projects,invitations);var one=new PersonalPortfolioBatchController.ProjectKey("t","allowed");var two=new PersonalPortfolioBatchController.ProjectKey("t","revoked");
  assertEquals(List.of(two),controller.validate(auth,new PersonalPortfolioBatchController.ValidateRequest(List.of(one,two))).result().denied());
  assertThrows(IllegalArgumentException.class,()->controller.validate(auth,new PersonalPortfolioBatchController.ValidateRequest(List.of(one,one))));
  when(projects.get(context,allowed)).thenThrow(new IllegalStateException("unavailable"));assertThrows(IllegalStateException.class,()->controller.validate(auth,new PersonalPortfolioBatchController.ValidateRequest(List.of(one))));
 }
 @Test void traversesProjectPagesBeyondInitialAggregationAndRejectsChangedCursor(){
  var portfolio=mock(PersonalPortfolioController.class);var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var auth=mock(JwtAuthenticationToken.class);
  var tenant=new TenantId("t");var actor=new SubjectRef("issuer","alice",true);var context=new TrustedRequestContext(actor,tenant,"test");
  var refs=new ArrayList<ProjectRef>();for(int i=0;i<205;i++)refs.add(new ProjectRef(tenant,String.format("p%03d",i)));
  when(identities.authenticatedSubject(auth)).thenReturn(actor);when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(contexts.forProject(eq(auth),any())).thenReturn(context);
  when(memberships.choicesPage(actor,null,1)).thenReturn(new TenantChoicePage(List.of(new TenantChoice(tenant,"组织")),null,false));when(memberships.choicesPage(actor,"t",1)).thenReturn(new TenantChoicePage(List.of(),null,false));
  when(projects.listPage(eq(context),eq(tenant),nullable(String.class),eq(30))).thenAnswer(call->{String after=call.getArgument(2);int start=after==null?0:Integer.parseInt(after.substring(1))+1,end=Math.min(start+30,refs.size());return new ProjectPage(refs.subList(start,end).stream().map(ref->new ProjectSummary(ref,ref.localId())).toList(),end<refs.size()?refs.get(end-1).localId():null);});
  when(invitations.incomingPage(context,tenant,null,30)).thenReturn(new ProjectInvitationPage(List.of(),null));when(projects.get(eq(context),any())).thenAnswer(call->new ProjectSummary(call.getArgument(1),"项目"));
  when(portfolio.collect(eq(auth),any(),isNull(),isNull(),eq(false))).thenAnswer(call->{ProjectRef ref=call.getArgument(1);var item=new WorkItemView(new WorkItemId(UUID.nameUUIDFromBytes(ref.localId().getBytes(java.nio.charset.StandardCharsets.UTF_8))),ref,ref.localId());return new PersonalPortfolioController.Result(List.of(new PersonalPortfolioController.Entry(new ProjectSummary(ref,ref.localId()),item,WorkItemPriority.NORMAL,null,null,null)),false,false,null,false,false,false,null);});
  var controller=new PersonalPortfolioBatchController(portfolio,identities,contexts,memberships,projects,invitations);
  var first=controller.collect(auth,null);assertEquals(30,first.items().size());assertNotNull(first.nextCursor());assertFalse(first.incomplete());
  var all=new HashSet<ProjectRef>();first.items().forEach(row->all.add(row.project().project()));var cursor=first.nextCursor();int pages=1;
  while(cursor!=null && pages++<20){var next=controller.collect(auth,cursor);assertFalse(next.incomplete());next.items().forEach(row->all.add(row.project().project()));cursor=next.nextCursor();}
  assertNull(cursor);assertEquals(new HashSet<>(refs),all);
  // A removal at the front and an addition at the end keeps the page size unchanged.
  // The previously returned boundary must still be present before advancing.
  when(projects.listPage(context,tenant,null,30)).thenReturn(new ProjectPage(refs.subList(1,31).stream().map(ref->new ProjectSummary(ref,ref.localId())).toList(),"p030"));
  assertThrows(IllegalArgumentException.class,()->controller.collect(auth,first.nextCursor()));
  when(projects.listPage(context,tenant,null,30)).thenReturn(new ProjectPage(refs.subList(0,29).stream().map(ref->new ProjectSummary(ref,ref.localId())).toList(),"p028"));
  assertThrows(IllegalArgumentException.class,()->controller.collect(auth,first.nextCursor()));assertThrows(IllegalArgumentException.class,()->controller.collect(auth,"!"));
 }
}
