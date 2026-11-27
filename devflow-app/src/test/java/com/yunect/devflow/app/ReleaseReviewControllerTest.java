package com.yunect.devflow.app;
import com.yunect.devflow.release.api.ReleaseReviewPort;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class ReleaseReviewControllerTest {
 @Test void validatesInputAndDeniesUnauthorized() throws Exception {
  var contexts=mock(ProjectContextFactory.class);var reviews=mock(ReleaseReviewPort.class);var mvc=MockMvcBuilders.standaloneSetup(new ReleaseReviewController(contexts,reviews)).build();var path="/api/v1/tenants/t/projects/p/versions/123e4567-e89b-12d3-a456-426614174000/reviews";
  mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}" )).andExpect(status().isBadRequest());
  when(reviews.list(isNull(),any(),any(),isNull(),eq(20))).thenThrow(new SecurityException());mvc.perform(get(path)).andExpect(status().isForbidden());
  when(reviews.record(isNull(),any(),any(),eq(1L),any(),any(),any(),any())).thenThrow(new IllegalStateException());mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\"123e4567-e89b-12d3-a456-426614174001\",\"versionRevision\":1,\"outcome\":\"APPROVED\",\"rationale\":\"ok\",\"evidence\":\"\"}")).andExpect(status().isConflict());
 }
}
