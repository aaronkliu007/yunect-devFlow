package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacityPlanPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class ProjectCapacityComparisonControllerTest {
 @Test void deniesComparisonWithoutProjectTimePermission(){var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var plans=mock(ProjectCapacityPlanPort.class);var time=mock(TimeEntryService.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("iss","member",true),project.tenantId(),"r");when(contexts.forProject(auth,project)).thenReturn(actor);doThrow(new ProjectAccessDeniedException("denied")).when(access).requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);var controller=new ProjectCapacityComparisonController(contexts,access,plans,time);assertThrows(ProjectAccessDeniedException.class,()->controller.compare(auth,"t","p",LocalDate.of(2026,11,22)));verifyNoInteractions(plans,time);}
 @Test void combinesPlansWithReportedTimeAndChecksSeparatePermission(){var contexts=mock(ProjectContextFactory.class);var access=mock(ProjectAccessPort.class);var plans=mock(ProjectCapacityPlanPort.class);var time=mock(TimeEntryService.class);var auth=mock(JwtAuthenticationToken.class);var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("iss","manager",true),project.tenantId(),"r");var date=LocalDate.of(2026,11,22);when(contexts.forProject(auth,project)).thenReturn(actor);var plan=new ProjectCapacityPlanPort.Plan("iss","alice",date,1,new BigDecimal("4"),"","iss","manager",LocalDateTime.now());when(plans.list(actor,project,date)).thenReturn(new ProjectCapacityPlanPort.Page(List.of(plan),true));when(time.summary(eq(actor),eq(project),any())).thenReturn(new TimeEntrySummary(1,new BigDecimal("3"),List.of(new TimeEntrySummaryPerson("iss","bob",1,new BigDecimal("3"))),List.of(),List.of()));var result=new ProjectCapacityComparisonController(contexts,access,plans,time).compare(auth,"t","p",date).result();assertTrue(result.plansIncomplete());assertEquals(2,result.items().size());assertNull(result.items().stream().filter(x->x.subject().equals("alice")).findFirst().orElseThrow().reportedHours());assertNull(result.items().stream().filter(x->x.subject().equals("bob")).findFirst().orElseThrow().plannedHours());verify(access,atLeast(2)).requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);}
}
