package com.yunect.devflow.app;
import com.yunect.devflow.weekly.internal.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class WeeklyReportControllerTest {
 @Test void deniesUnauthorizedAndReportsConflicts() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var policy=mock(JdbcWeeklyPolicy.class);var snapshots=mock(JdbcWeeklySnapshot.class);var reports=mock(JdbcWeeklyReport.class);var mvc=MockMvcBuilders.standaloneSetup(new WeeklyReportController(contexts,policy,snapshots,reports,mock(JdbcWeeklyAttempts.class))).build();var path="/api/v1/tenants/t/projects/p/weekly-reports";
  mvc.perform(put(path+"/policy").contentType(MediaType.APPLICATION_JSON).content("{}" )).andExpect(status().isBadRequest());
  mvc.perform(post(path+"/2026-11-16/submit").contentType(MediaType.APPLICATION_JSON).content("{}" )).andExpect(status().isBadRequest());
  when(reports.generate(isNull(),any(),any())).thenThrow(new SecurityException());mvc.perform(post(path+"/2026-11-16/generate")).andExpect(status().isForbidden());
  when(reports.update(isNull(),any(),any(),anyLong(),anyString(),anyString())).thenThrow(new IllegalStateException());mvc.perform(put(path+"/2026-11-16").contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"summary\":\"x\",\"risks\":\"\"}")).andExpect(status().isConflict());
 }
}
