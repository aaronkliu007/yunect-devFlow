package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ManualDecompositionTargetTest {
    @Test void inheritsSnapshotAndDoesNotOverwriteLaterManualChoice() {
        var requirements=mock(RequirementReadPort.class); var links=mock(WorkItemRequirementLinkService.class);
        var initial=mock(InitialWorkItemCreationService.class); var sourceTargets=mock(RequirementTargetVersionPort.class);
        var targets=mock(WorkItemTargetVersionPort.class); var items=mock(WorkItemQueryService.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");
        var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");
        var requirement=UUID.randomUUID();var task=new WorkItemId(UUID.randomUUID());var target=UUID.randomUUID();
        var snapshot=new ManualDecomposition.TargetSnapshot(1,target,1L);
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));
        when(initial.createWithInitialPlan(eq(actor),eq(task),any())).thenReturn(new WorkItemView(task,project,"任务"));
        when(links.requirementLink(actor,project,task)).thenReturn(new WorkItemRequirementLink(requirement,1));
        when(sourceTargets.get(actor,project,requirement)).thenReturn(new RequirementTargetVersion(1,target,1L,"V1"));
        when(items.get(actor,project,task)).thenReturn(new WorkItemView(task,project,"任务"));
        when(targets.get(actor,project,task)).thenReturn(new WorkItemTargetVersion(0,null,null,null),new WorkItemTargetVersion(1,target,1L,"V1"),new WorkItemTargetVersion(2,UUID.randomUUID(),1L,"V2"));
        var service=new ManualDecomposition(requirements,links,initial,sourceTargets,targets,items);
        var tasks=List.of(new ManualDecomposition.Candidate(task.value(),"任务"));
        assertEquals(ManualDecomposition.Outcome.LINKED,service.create(actor,project,requirement,1,tasks,snapshot).getFirst().outcome());
        assertEquals(ManualDecomposition.Outcome.LINKED,service.create(actor,project,requirement,1,tasks,snapshot).getFirst().outcome());
        assertEquals(ManualDecomposition.Outcome.TARGET_CONFLICT,service.create(actor,project,requirement,1,tasks,snapshot).getFirst().outcome());
        verify(targets,times(1)).change(eq(actor),eq(project),eq(task),anyLong(),eq(0L),any(),eq(target),eq(1L));
    }
    @Test void changedRequirementTargetDoesNotChangeTaskTarget() {
        var requirements=mock(RequirementReadPort.class);var links=mock(WorkItemRequirementLinkService.class);var initial=mock(InitialWorkItemCreationService.class);
        var sourceTargets=mock(RequirementTargetVersionPort.class);var targets=mock(WorkItemTargetVersionPort.class);var items=mock(WorkItemQueryService.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");
        var requirement=UUID.randomUUID();var task=new WorkItemId(UUID.randomUUID());var target=UUID.randomUUID();
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));
        when(initial.createWithInitialPlan(eq(actor),eq(task),any())).thenReturn(new WorkItemView(task,project,"任务"));
        when(links.requirementLink(actor,project,task)).thenReturn(new WorkItemRequirementLink(requirement,1));
        when(sourceTargets.get(actor,project,requirement)).thenReturn(new RequirementTargetVersion(2,UUID.randomUUID(),1L,"V2"));
        var service=new ManualDecomposition(requirements,links,initial,sourceTargets,targets,items);
        assertEquals(ManualDecomposition.Outcome.TARGET_CONFLICT,service.create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(task.value(),"任务")),new ManualDecomposition.TargetSnapshot(1,target,1L)).getFirst().outcome());
        verifyNoInteractions(targets);
    }
}
