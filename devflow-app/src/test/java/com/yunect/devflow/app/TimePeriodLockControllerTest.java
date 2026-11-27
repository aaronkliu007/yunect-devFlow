package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.internal.*;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class TimePeriodLockControllerTest {
 @Test void exposesLockAndMapsPermissionAndConflicts() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var service=mock(JdbcTimePeriodLock.class);var mvc=MockMvcBuilders.standaloneSetup(new TimePeriodLockController(contexts,service)).setControllerAdvice(new WorkItemExceptionHandler()).build();var path="/api/v1/tenants/t/projects/p/time-period-lock";var id=UUID.randomUUID();
  when(service.getForEntry(nullable(TrustedRequestContext.class),any())).thenReturn(new JdbcTimePeriodLock.State(LocalDate.of(2026,11,19),1));mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.result.lockedThrough").value("2026-11-19"));
  when(service.update(nullable(TrustedRequestContext.class),any(),eq(1L),eq(id),eq(LocalDate.of(2026,11,19)),eq("结算"))).thenThrow(new TimeEntryConflictException());String body="{\"expectedRevision\":1,\"requestId\":\""+id+"\",\"lockedThrough\":\"2026-11-19\",\"reason\":\"结算\"}";mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
  when(service.history(nullable(TrustedRequestContext.class),any(),eq(50))).thenThrow(new ProjectAccessDeniedException("hidden"));mvc.perform(get(path+"/history")).andExpect(status().isForbidden()).andExpect(content().string(""));
  mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"解锁\"}")).andExpect(status().isBadRequest());
  mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1,\"requestId\":\""+UUID.randomUUID()+"\",\"reason\":\"解锁\"}")).andExpect(status().isBadRequest());
 }
}
