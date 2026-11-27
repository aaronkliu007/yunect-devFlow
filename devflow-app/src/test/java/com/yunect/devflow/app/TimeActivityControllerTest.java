package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.time.api.TimeActivityConflictException;
import com.yunect.devflow.time.api.TimeActivityDirectory;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TimeActivityControllerTest {
    @Test void reportsConflictAndPermissionErrorsWithoutInternalDetails() throws Exception {
        var service=mock(TimeActivityDirectory.class);var contexts=mock(ProjectContextFactory.class);
        var mvc=MockMvcBuilders.standaloneSetup(new TimeActivityController(contexts,service)).setControllerAdvice(new TimeActivityExceptionHandler()).build();
        var id=UUID.randomUUID();when(service.create(nullable(TrustedRequestContext.class),any(),eq(id),eq("研发"))).thenThrow(new TimeActivityConflictException());
        mvc.perform(post("/api/v1/tenants/t/projects/p/time-activities").contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+id+"\",\"name\":\"研发\"}")).andExpect(status().isConflict());
        when(service.list(nullable(TrustedRequestContext.class),any())).thenThrow(new ProjectAccessDeniedException("sensitive"));
        mvc.perform(get("/api/v1/tenants/t/projects/p/time-activities")).andExpect(status().isForbidden()).andExpect(content().string(""));
    }
}
