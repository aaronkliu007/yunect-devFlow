package com.yunect.devflow.app;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class WeeklyActionsControllerRecoveryTest {
 @Test void reportsUnconfirmedCreationAsRetryableInsteadOfConflict() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var weekly=mock(WeeklyProjectOperations.class);
  when(weekly.createAction(any(),any(),any(),any(),anyString(),any(),isNull(),isNull(),eq(false))).thenThrow(new com.yunect.devflow.weekly.internal.WeeklyActionCreationPendingException(new IllegalStateException()));
  var mvc=MockMvcBuilders.standaloneSetup(new WeeklyActionsController(contexts,weekly)).build();
  // The standalone test has no authenticated principal; provide the context expected by the facade.
  var actor=mock(com.yunect.devflow.security.api.TrustedRequestContext.class);when(contexts.forProject(isNull(),any())).thenReturn(actor);
  mvc.perform(post("/api/v1/tenants/t/projects/p/weekly-reports/2026-11-23/actions").contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":\"11111111-1111-4111-8111-111111111111\",\"title\":\"跟进\",\"requestId\":\"22222222-2222-4222-8222-222222222222\"}")).andExpect(status().isServiceUnavailable());
 }
}
