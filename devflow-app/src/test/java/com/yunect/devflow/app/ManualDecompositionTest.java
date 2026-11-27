package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.api.RequirementVersion;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ManualDecompositionTest {
    private static InitialWorkItemCreationService sourceBound(IdempotentWorkItemCommandService commands) { return (actor,id,plan)->commands.create(actor,id,plan.command()); }
    @Test void internalCallFailsClosedWithoutSourceBoundCreation() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");
        var service=new ManualDecomposition(requirements,links,null);
        assertThrows(IllegalStateException.class,()->service.create(actor,project,UUID.randomUUID(),1,List.of(new ManualDecomposition.Candidate(UUID.randomUUID(),"任务"))));
        verifyNoInteractions(requirements,commands,links);
    }
    @Test void bindsUnplannedCreationToTheSourceRequirementWhenSupported() {
        var commands=mock(IdempotentWorkItemCommandService.class);var initial=mock(InitialWorkItemCreationService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));
        when(initial.createWithInitialPlan(eq(actor),eq(id),any())).thenReturn(new WorkItemView(id,project,"任务"));
        var result=new ManualDecomposition(requirements,links,initial).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务")));
        assertEquals(ManualDecomposition.Outcome.LINKED,result.getFirst().outcome());
        var plan=org.mockito.ArgumentCaptor.forClass(InitialWorkItemPlan.class);verify(initial).createWithInitialPlan(eq(actor),eq(id),plan.capture());assertEquals(requirement,plan.getValue().sourceRequirement());assertEquals(1,plan.getValue().sourceVersion());verifyNoInteractions(commands);
    }
    @Test void forwardsTheSelectedPriorityWithTheExactSource() {
        var initial=mock(InitialWorkItemCreationService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));
        when(initial.createWithInitialPlan(eq(actor),eq(id),any())).thenReturn(new WorkItemView(id,project,"紧急任务"));
        var candidate=new ManualDecomposition.Candidate(id.value(),"紧急任务",null,null,null,true,WorkItemPriority.URGENT);
        assertEquals(ManualDecomposition.Outcome.LINKED,new ManualDecomposition(requirements,links,initial).create(actor,project,requirement,1,List.of(candidate)).getFirst().outcome());
        var plan=org.mockito.ArgumentCaptor.forClass(InitialWorkItemPlan.class);verify(initial).createWithInitialPlan(eq(actor),eq(id),plan.capture());assertEquals(WorkItemPriority.URGENT,plan.getValue().priority());assertEquals(requirement,plan.getValue().sourceRequirement());
    }
    @Test void reportsCreationConflictSeparatelyFromUncertainFailure() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));when(commands.create(eq(actor),eq(id),any())).thenThrow(new WorkItemOperationConflictException());
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务")));
        assertEquals(ManualDecomposition.Outcome.CREATE_CONFLICT,result.getFirst().outcome());verify(links,never()).linkRequirement(any(),any(),any(),anyLong(),any(),anyLong());
    }
    @Test void reportsRejectedCandidateWithoutLabelingItAnUncertainNetworkFailure() {
        var commands=mock(IdempotentWorkItemCommandService.class);var initial=mock(InitialWorkItemCreationService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));when(initial.createWithInitialPlan(eq(actor),eq(id),any())).thenThrow(new WorkItemCreationRejectedException());
        var candidate=new ManualDecomposition.Candidate(id.value(),"任务",new SubjectRef("issuer","unavailable",true),null,null,true);
        var result=new ManualDecomposition(requirements,links,initial).create(actor,project,requirement,1,List.of(candidate));
        assertEquals(ManualDecomposition.Outcome.CREATE_REJECTED,result.getFirst().outcome());verify(links,never()).linkRequirement(any(),any(),any(),anyLong(),any(),anyLong());
    }
    @Test void genericIllegalArgumentDoesNotClaimThatNoWriteOccurred() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));when(commands.create(eq(actor),eq(id),any())).thenThrow(new IllegalArgumentException("response decoding failed"));
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务")));
        assertEquals(ManualDecomposition.Outcome.CREATE_FAILED,result.getFirst().outcome());
    }
    @Test void unavailableAssigneeReportsAnUncertainEarlierOutcome() {
        var commands=mock(IdempotentWorkItemCommandService.class);var initial=mock(InitialWorkItemCreationService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));when(initial.createWithInitialPlan(eq(actor),eq(id),any())).thenThrow(new WorkItemAssigneeUnavailableException());
        var candidate=new ManualDecomposition.Candidate(id.value(),"任务",new SubjectRef("issuer","dev",true),null,null,true);
        var result=new ManualDecomposition(requirements,links,initial).create(actor,project,requirement,1,List.of(candidate));
        assertEquals(ManualDecomposition.Outcome.ASSIGNEE_UNAVAILABLE,result.getFirst().outcome());
    }
    @Test void retryDoesNotReattachAnIntentionallyUnlinkedTask() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));when(commands.create(eq(actor),eq(id),any())).thenReturn(new WorkItemView(id,project,"任务",WorkItemStatus.TODO,3));
        when(links.requirementLinkHistory(actor,project,id)).thenReturn(List.of(new WorkItemRequirementLinkEvent(2,null,null,requirement,1L,"issuer","user",java.time.Instant.now()),new WorkItemRequirementLinkEvent(3,requirement,1L,null,null,"issuer","user",java.time.Instant.now())));
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务")));
        assertEquals(ManualDecomposition.Outcome.LINK_CONFLICT,result.getFirst().outcome());verify(links,never()).linkRequirement(any(),any(),any(),anyLong(),any(),anyLong());
    }
    @Test void plannedCandidateUsesTheInitialCreationPortAndKeepsTheSamePlanOnRetry() {
        var commands=mock(IdempotentWorkItemCommandService.class); var initial=mock(InitialWorkItemCreationService.class); var links=mock(WorkItemRequirementLinkService.class); var requirements=mock(RequirementReadPort.class);
        var actor=new TrustedRequestContext(new SubjectRef("issuer","planner",true),new TenantId("t"),"r"); var project=new ProjectRef(new TenantId("t"),"p"); var requirement=UUID.randomUUID(); var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求",""));
        when(initial.createWithInitialPlan(eq(actor),eq(id),any())).thenReturn(new WorkItemView(id,project,"任务"));
        var candidate=new ManualDecomposition.Candidate(id.value(),"任务",new SubjectRef("issuer","dev",true),java.time.LocalDate.of(2026,12,1),java.time.LocalDate.of(2026,12,5),true);
        var service=new ManualDecomposition(requirements,links,initial); assertEquals(ManualDecomposition.Outcome.LINKED,service.create(actor,project,requirement,1,List.of(candidate)).getFirst().outcome());
        verify(initial).createWithInitialPlan(eq(actor),eq(id),argThat(value->value.assignee().subject().equals("dev") && value.dueDate().equals(java.time.LocalDate.of(2026,12,5)))); verify(commands,never()).create(any(),any(),any());
    }
    @Test void stopsBeforeNextCandidateIfSourceChangesAfterCreateFailure() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var first=new WorkItemId(UUID.randomUUID());var second=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求","旧"),new RequirementVersion(requirement,project,2,"需求","新"));
        when(commands.create(eq(actor),eq(first),any())).thenThrow(new IllegalStateException("outcome uncertain"));
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(first.value(),"一"),new ManualDecomposition.Candidate(second.value(),"二")));
        assertEquals(ManualDecomposition.Outcome.CREATE_FAILED,result.getFirst().outcome());assertEquals(ManualDecomposition.Outcome.SOURCE_CHANGED,result.getLast().outcome());verify(commands,never()).create(eq(actor),eq(second),any());
    }

    @Test void stopsBeforeNextCandidateIfSourceCannotBeCheckedAfterLinkFailure() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var first=new WorkItemId(UUID.randomUUID());var second=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求","旧")).thenThrow(new IllegalStateException("unavailable"));
        when(commands.create(eq(actor),eq(first),any())).thenReturn(new WorkItemView(first,project,"一"));when(links.requirementLink(actor,project,first)).thenThrow(new IllegalStateException("outcome uncertain"));
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(first.value(),"一"),new ManualDecomposition.Candidate(second.value(),"二")));
        assertEquals(ManualDecomposition.Outcome.LINK_PENDING,result.getFirst().outcome());assertEquals(ManualDecomposition.Outcome.SOURCE_UNVERIFIED,result.getLast().outcome());verify(commands,never()).create(eq(actor),eq(second),any());
    }

    @Test void revokedRequirementAccessStopsFurtherCreation() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var first=new WorkItemId(UUID.randomUUID());var second=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求","旧")).thenThrow(new SecurityException("revoked"));when(commands.create(eq(actor),eq(first),any())).thenThrow(new IllegalStateException("outcome uncertain"));
        var service=new ManualDecomposition(requirements,links,sourceBound(commands));assertThrows(SecurityException.class,()->service.create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(first.value(),"一"),new ManualDecomposition.Candidate(second.value(),"二"))));verify(commands,never()).create(eq(actor),eq(second),any());
    }

    @Test void rechecksBetweenSuccessfulCandidates() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var first=new WorkItemId(UUID.randomUUID());var second=new WorkItemId(UUID.randomUUID());
        var old=new RequirementVersion(requirement,project,1,"需求","旧");when(requirements.getCurrent(actor,project,requirement)).thenReturn(old,old,new RequirementVersion(requirement,project,2,"需求","新"));when(commands.create(eq(actor),eq(first),any())).thenReturn(new WorkItemView(first,project,"一"));
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(first.value(),"一"),new ManualDecomposition.Candidate(second.value(),"二")));
        assertEquals(ManualDecomposition.Outcome.LINKED,result.getFirst().outcome());assertEquals(ManualDecomposition.Outcome.SOURCE_CHANGED,result.getLast().outcome());verify(commands,never()).create(eq(actor),eq(second),any());
    }
    @Test void stopsWhenTheRequirementCannotBeRecheckedAfterWriting() {
        var commands = mock(IdempotentWorkItemCommandService.class); var links = mock(WorkItemRequirementLinkService.class);
        var requirements = mock(RequirementReadPort.class); var project = new ProjectRef(new TenantId("tenant"), "project");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "user", true), project.tenantId(), "request");
        var requirement = UUID.randomUUID(); var first = new WorkItemId(UUID.randomUUID()); var second = new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor, project, requirement)).thenReturn(new RequirementVersion(requirement, project, 1, "需求", "内容"))
                .thenThrow(new IllegalStateException("service unavailable"));
        when(commands.create(eq(actor), eq(first), any())).thenReturn(new WorkItemView(first, project, "任务一"));
        var result = new ManualDecomposition(requirements, links, sourceBound(commands)).create(actor, project, requirement, 1,
                List.of(new ManualDecomposition.Candidate(first.value(), "任务一"), new ManualDecomposition.Candidate(second.value(), "任务二")));
        assertEquals(ManualDecomposition.Outcome.LINKED_SOURCE_UNVERIFIED, result.getFirst().outcome());
        assertEquals(ManualDecomposition.Outcome.SOURCE_UNVERIFIED, result.getLast().outcome());
        verify(commands, never()).create(eq(actor), eq(second), any());
    }

    @Test void flagsTaskWhenRequirementChangesDuringTheBatch() {
        var commands = mock(IdempotentWorkItemCommandService.class); var links = mock(WorkItemRequirementLinkService.class);
        var requirements = mock(RequirementReadPort.class); var project = new ProjectRef(new TenantId("tenant"), "project");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "user", true), project.tenantId(), "request");
        var requirement = UUID.randomUUID(); var first = new WorkItemId(UUID.randomUUID()); var second = new WorkItemId(UUID.randomUUID());
        var v1 = new RequirementVersion(requirement, project, 1, "需求", "旧版"); var v2 = new RequirementVersion(requirement, project, 2, "需求", "新版");
        when(requirements.getCurrent(actor, project, requirement)).thenReturn(v1, v2);
        when(commands.create(eq(actor), eq(first), any())).thenReturn(new WorkItemView(first, project, "任务一"));
        var result = new ManualDecomposition(requirements, links, sourceBound(commands)).create(actor, project, requirement, 1,
                List.of(new ManualDecomposition.Candidate(first.value(), "任务一"), new ManualDecomposition.Candidate(second.value(), "任务二")));
        assertEquals(ManualDecomposition.Outcome.LINKED_SOURCE_CHANGED, result.getFirst().outcome());
        assertEquals(ManualDecomposition.Outcome.SOURCE_CHANGED, result.getLast().outcome());
        verify(commands, never()).create(eq(actor), eq(second), any());
    }

    @Test void rejectsAnOutdatedRequirementBeforeCreatingAnyTask() {
        var commands = mock(IdempotentWorkItemCommandService.class); var links = mock(WorkItemRequirementLinkService.class);
        var requirements = mock(RequirementReadPort.class); var project = new ProjectRef(new TenantId("tenant"), "project");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "user", true), project.tenantId(), "request");
        var id = UUID.randomUUID();
        when(requirements.getCurrent(actor, project, id)).thenReturn(new RequirementVersion(id, project, 2, "需求", "最新内容"));
        var service = new ManualDecomposition(requirements, links, sourceBound(commands));
        assertThrows(RequirementVersionChangedException.class, () -> service.create(actor, project, id, 1, List.of(new ManualDecomposition.Candidate(UUID.randomUUID(), "任务"))));
        verifyNoInteractions(commands, links);
    }
    @Test void reportsConcurrentLinkConflictForManualReview() {
        var commands=mock(IdempotentWorkItemCommandService.class);var links=mock(WorkItemRequirementLinkService.class);var requirements=mock(RequirementReadPort.class);
        var project=new ProjectRef(new TenantId("tenant"),"project");var actor=new TrustedRequestContext(new SubjectRef("issuer","user",true),project.tenantId(),"request");var requirement=UUID.randomUUID();var id=new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor,project,requirement)).thenReturn(new RequirementVersion(requirement,project,1,"需求","内容"));when(commands.create(eq(actor),eq(id),any())).thenReturn(new WorkItemView(id,project,"任务"));
        when(links.linkRequirement(actor,project,id,1,requirement,1)).thenThrow(new WorkItemOperationConflictException());
        var result=new ManualDecomposition(requirements,links,sourceBound(commands)).create(actor,project,requirement,1,List.of(new ManualDecomposition.Candidate(id.value(),"任务")));
        assertEquals(ManualDecomposition.Outcome.LINK_CONFLICT,result.getFirst().outcome());verify(links,times(1)).linkRequirement(actor,project,id,1,requirement,1);verify(links,never()).unlinkRequirement(any(),any(),any(),anyLong());
    }
    @Test void reportsUnlinkedTaskAndRetriesWithoutLosingEarlierResults() {
        var commands = mock(IdempotentWorkItemCommandService.class); var links = mock(WorkItemRequirementLinkService.class);
        var requirements = mock(RequirementReadPort.class); var project = new ProjectRef(new TenantId("tenant"), "project");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "user", true), project.tenantId(), "request");
        var requirement = UUID.randomUUID(); var id = new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor, project, requirement)).thenReturn(new RequirementVersion(requirement, project, 1, "需求", "内容"));
        when(commands.create(eq(actor), eq(id), any())).thenReturn(new WorkItemView(id, project, "处理接口"));
        when(links.linkRequirement(actor, project, id, 1, requirement, 1)).thenThrow(new IllegalStateException("temporary failure"))
                .thenReturn(new WorkItemView(id, project, "处理接口", WorkItemStatus.TODO, 2));
        var service = new ManualDecomposition(requirements, links, sourceBound(commands)); var candidates = List.of(new ManualDecomposition.Candidate(id.value(), "处理接口"));
        assertEquals(ManualDecomposition.Outcome.LINK_PENDING, service.create(actor, project, requirement, 1, candidates).getFirst().outcome());
        assertEquals(ManualDecomposition.Outcome.LINKED, service.create(actor, project, requirement, 1, candidates).getFirst().outcome());
        verify(commands, times(2)).create(eq(actor), eq(id), any());
    }

    @Test void rejectsDuplicateIdsBeforeAnyWrite() {
        var commands = mock(IdempotentWorkItemCommandService.class); var links = mock(WorkItemRequirementLinkService.class);
        var requirements = mock(RequirementReadPort.class); var project = new ProjectRef(new TenantId("tenant"), "project");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "user", true), project.tenantId(), "request");
        var id = UUID.randomUUID(); var service = new ManualDecomposition(requirements, links, sourceBound(commands));
        assertThrows(IllegalArgumentException.class, () -> service.create(actor, project, UUID.randomUUID(), 1,
                List.of(new ManualDecomposition.Candidate(id, "一"), new ManualDecomposition.Candidate(id, "二"))));
        verifyNoInteractions(requirements, commands, links);
    }
    @Test void retryDoesNotRelinkACompletedTaskOrOverwriteAnotherRequirement() {
        var commands = mock(IdempotentWorkItemCommandService.class);
        var links = mock(WorkItemRequirementLinkService.class);
        var requirements = mock(RequirementReadPort.class);
        var project = new ProjectRef(new TenantId("tenant"), "project");
        var actor = new TrustedRequestContext(new SubjectRef("issuer", "user", true), project.tenantId(), "request");
        var requirement = UUID.randomUUID(); var taskId = new WorkItemId(UUID.randomUUID());
        when(requirements.getCurrent(actor, project, requirement)).thenReturn(new RequirementVersion(requirement, project, 1, "需求", "内容"));
        when(commands.create(eq(actor), eq(taskId), any())).thenReturn(new WorkItemView(taskId, project, "处理接口", WorkItemStatus.TODO, 2));
        when(links.requirementLink(actor, project, taskId)).thenReturn(new WorkItemRequirementLink(requirement, 1));
        var service = new ManualDecomposition(requirements, links, sourceBound(commands));
        var result = service.create(actor, project, requirement, 1, List.of(new ManualDecomposition.Candidate(taskId.value(), "处理接口")));
        assertEquals(ManualDecomposition.Outcome.LINKED, result.getFirst().outcome());
        verify(links, never()).linkRequirement(any(), any(), any(), anyLong(), any(), anyLong());
        when(links.requirementLink(actor, project, taskId)).thenReturn(new WorkItemRequirementLink(UUID.randomUUID(), 1));
        result = service.create(actor, project, requirement, 1, List.of(new ManualDecomposition.Candidate(taskId.value(), "处理接口")));
        assertEquals(ManualDecomposition.Outcome.LINK_CONFLICT, result.getFirst().outcome());
        verify(links, never()).linkRequirement(any(), any(), any(), anyLong(), any(), anyLong());
    }
}
