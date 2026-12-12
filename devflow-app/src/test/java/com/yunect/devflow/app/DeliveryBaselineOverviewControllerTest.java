package com.yunect.devflow.app;

import com.yunect.devflow.baseline.api.ProjectBaselinePort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementChangePort;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.time.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DeliveryBaselineOverviewControllerTest {
 @Test void reportsOnlyAuthorizedEffectiveTimeAndPreservesBaselineWhenTimeUnavailable() {
  var identities=mock(OidcContextFactory.class);var contexts=mock(ProjectContextFactory.class);var memberships=mock(TenantMembershipDirectoryPort.class);var projects=mock(ProjectDirectoryPort.class);var invitations=mock(ProjectInvitationPort.class);var access=mock(ProjectAccessPort.class);var baselines=mock(ProjectBaselinePort.class);var times=mock(TimeEntryService.class);var auth=mock(JwtAuthenticationToken.class);
  @SuppressWarnings("unchecked") ObjectProvider<RequirementChangePort> changes=mock(ObjectProvider.class);
  @SuppressWarnings("unchecked") ObjectProvider<TimeEntryService> timeProvider=mock(ObjectProvider.class);
  var subject=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var good=new ProjectRef(tenant,"good");var denied=new ProjectRef(tenant,"denied");var failed=new ProjectRef(tenant,"failed");var revoked=new ProjectRef(tenant,"revoked");var context=new TrustedRequestContext(subject,tenant,"test");
  when(identities.authenticatedSubject(auth)).thenReturn(subject);when(memberships.choices(subject)).thenReturn(new TenantChoices(List.of(new TenantChoice(tenant,"组织")),false));when(identities.create(eq(auth),eq(tenant),anyString())).thenReturn(context);when(projects.listPage(context,tenant,null,100)).thenReturn(new ProjectPage(List.of(good,denied,failed,revoked).stream().map(p->new ProjectSummary(p,p.localId())).toList(),null));when(invitations.incomingPage(context,tenant,null,100)).thenReturn(new ProjectInvitationPage(List.of(),null));when(contexts.forProject(eq(auth),any())).thenReturn(context);when(projects.get(eq(context),any())).thenAnswer(i->new ProjectSummary(i.getArgument(1),"项目"));when(timeProvider.getIfAvailable()).thenReturn(times);
  doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(context,denied,ProjectAction.VIEW_PROJECT_TIME);
  doNothing().doThrow(new ProjectAccessDeniedException("revoked")).when(access).requireAccess(context,revoked,ProjectAction.VIEW_PROJECT_TIME);
  when(times.summary(eq(context),eq(good),any())).thenReturn(new TimeEntrySummary(2,new BigDecimal("12.50"),List.of(),List.of(),List.of()));when(times.summary(eq(context),eq(revoked),any())).thenReturn(new TimeEntrySummary(1,BigDecimal.TEN,List.of(),List.of(),List.of()));when(times.summary(eq(context),eq(failed),any())).thenThrow(new IllegalStateException("unavailable"));
  var result=new DeliveryBaselineOverviewController(identities,contexts,memberships,projects,invitations,access,baselines,changes,timeProvider).list(auth).result();var byProject=new HashMap<ProjectRef,DeliveryBaselineOverviewController.Entry>();result.items().forEach(entry->byProject.put(entry.project().project(),entry));
  assertEquals(4,byProject.size());assertTrue(result.incomplete());assertEquals(new BigDecimal("12.50"),byProject.get(good).registeredHours());assertEquals("AVAILABLE",byProject.get(good).registeredHoursStatus());assertEquals("NO_ACCESS",byProject.get(denied).registeredHoursStatus());assertNull(byProject.get(revoked).registeredHours());assertEquals("NO_ACCESS",byProject.get(revoked).registeredHoursStatus());assertEquals("UNAVAILABLE",byProject.get(failed).registeredHoursStatus());
  verify(times,never()).summary(eq(context),eq(denied),any());verify(times).summary(eq(context),eq(good),argThat(filter->filter.activeOnly() && filter.from()==null && filter.to()==null));
  when(timeProvider.getIfAvailable()).thenReturn(null);var disabled=new DeliveryBaselineOverviewController(identities,contexts,memberships,projects,invitations,access,baselines,changes,timeProvider).list(auth).result();assertTrue(disabled.items().stream().allMatch(entry->entry.registeredHours()==null && entry.registeredHoursStatus().equals("DISABLED")));
 }
}
