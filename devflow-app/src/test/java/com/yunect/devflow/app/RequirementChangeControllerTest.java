package com.yunect.devflow.app;
import com.yunect.devflow.baseline.internal.JdbcProjectBaseline;
import com.yunect.devflow.baseline.api.ProjectBaseline;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementChange;
import com.yunect.devflow.requirement.internal.RequirementChangeService;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class RequirementChangeControllerTest {
 @Test void rejectsExcessiveReductionBeforeStartingChange() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var changes=mock(RequirementChangeService.class);var baselines=mock(JdbcProjectBaseline.class);var access=mock(ProjectAccessPort.class);var tenant=new TenantId("t");var actor=new TrustedRequestContext(new SubjectRef("iss","manager",true),tenant,"r");var req=UUID.randomUUID();var id=UUID.randomUUID();var time=LocalDateTime.now();
  var pending=new RequirementChange(id,req,1,"缩减范围","OA-2",new BigDecimal("-11.00"),"PENDING",false,"iss","manager",null,null,time,null,null,null,null,null,null,null,null,null,null,null,null);
  when(contexts.forProject(any(),any())).thenReturn(actor);when(changes.get(eq(actor),any(),eq(id))).thenReturn(pending);when(baselines.get(eq(actor),any())).thenReturn(new ProjectBaseline(UUID.randomUUID(),BigDecimal.TEN,"OA","","iss","manager",time));when(baselines.ledger(eq(actor),any(),isNull(),eq(1))).thenReturn(new com.yunect.devflow.baseline.api.BaselineLedger(BigDecimal.TEN,java.util.List.of(),null));
  var mvc=MockMvcBuilders.standaloneSetup(new RequirementChangeController(contexts,changes,baselines,access)).build();mvc.perform(post("/api/v1/tenants/t/projects/p/requirements/"+req+"/changes/"+id+"/start")).andExpect(status().isConflict());verify(changes,never()).start(any(),any(),any());verify(baselines,never()).recordConfirmedChange(any(),any(),any(),any(),any(),any());
 }
 @Test void startsApprovedChangeThenPostsBaseline() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var changes=mock(RequirementChangeService.class);var baselines=mock(JdbcProjectBaseline.class);var access=mock(ProjectAccessPort.class);var tenant=new TenantId("t");var actor=new TrustedRequestContext(new SubjectRef("iss","manager",true),tenant,"r");var req=UUID.randomUUID();var id=UUID.randomUUID();var time=LocalDateTime.now();var pending=new RequirementChange(id,req,1,"新增范围","OA-1",new BigDecimal("10.00"),"PENDING",false,"iss","manager",null,null,time,null,null,null,null,null,null,null,null,null,null,null,null);var started=new RequirementChange(id,req,1,"新增范围","OA-1",new BigDecimal("10.00"),"IN_PROGRESS",false,"iss","manager","iss","manager",time,time,null,null,null,null,null,null,null,null,null,null,null);var posted=new RequirementChange(id,req,1,"新增范围","OA-1",new BigDecimal("10.00"),"IN_PROGRESS",true,"iss","manager","iss","manager",time,time,null,null,null,null,null,null,null,null,null,null,null);when(contexts.forProject(any(),any())).thenReturn(actor);when(changes.get(eq(actor),any(),eq(id))).thenReturn(pending);when(baselines.get(eq(actor),any())).thenReturn(new ProjectBaseline(UUID.randomUUID(),BigDecimal.TEN,"OA", "","iss","manager",time));when(baselines.ledger(eq(actor),any(),isNull(),eq(1))).thenReturn(new com.yunect.devflow.baseline.api.BaselineLedger(BigDecimal.TEN,java.util.List.of(),null));when(changes.start(eq(actor),any(),eq(id))).thenReturn(started);when(changes.markPosted(eq(actor),any(),eq(id))).thenReturn(posted);var mvc=MockMvcBuilders.standaloneSetup(new RequirementChangeController(contexts,changes,baselines,access)).build();mvc.perform(post("/api/v1/tenants/t/projects/p/requirements/"+req+"/changes/"+id+"/start")).andExpect(status().isOk()).andExpect(jsonPath("$.result.baselinePosted").value(true));var order=inOrder(changes,baselines);order.verify(changes).get(eq(actor),any(),eq(id));order.verify(baselines).get(eq(actor),any());order.verify(changes).start(eq(actor),any(),eq(id));order.verify(baselines).recordConfirmedChange(eq(actor),any(),eq(id),eq(new BigDecimal("10.00")),eq("OA-1"),eq("新增范围"));order.verify(changes).markPosted(eq(actor),any(),eq(id));
 }
}
