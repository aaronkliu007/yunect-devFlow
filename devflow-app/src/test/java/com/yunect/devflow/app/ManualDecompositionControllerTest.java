package com.yunect.devflow.app;

import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.workitem.api.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ManualDecompositionControllerTest {
    @Test void doesNotWriteWhenSourceBoundCreationIsUnavailable() {
        var contexts=mock(ProjectContextFactory.class);var requirements=mock(RequirementReadPort.class);var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);
        @SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> initial=mock(ObjectProvider.class);
        var controller=new ManualDecompositionController(contexts,requirements,links,initial,mock(ObjectProvider.class),mock(ObjectProvider.class),mock(ObjectProvider.class));
        var input=new ManualDecompositionController.Input(1,List.of(new ManualDecompositionController.CandidateInput(UUID.randomUUID(),"任务",null)));
        var error=assertThrows(ResponseStatusException.class,()->controller.create(null,"tenant","project",UUID.randomUUID(),input));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,error.getStatusCode());verifyNoInteractions(contexts,requirements,commands,links);
    }
}
