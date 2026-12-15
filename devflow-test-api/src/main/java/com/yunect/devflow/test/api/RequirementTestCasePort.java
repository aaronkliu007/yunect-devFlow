package com.yunect.devflow.test.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface RequirementTestCasePort {
    record Entry(UUID id,long version,String title,Long requirementVersion) {}
    record Page(List<Entry> items,UUID nextCursor) { public Page { items=List.copyOf(items); } }
    record Summary(long currentVersion,long olderVersion,long newerVersion,long unknownVersion) {}
    record ReleaseEvidence(long plannedCases,long pending,long blocked,long passed,long failed,long skipped,long cancelled,long unknown) {}
    record EvidenceAssignment(UUID id,UUID planId,String planTitle,UUID caseId,long caseVersion,String caseTitle,String assigneeIssuer,String assigneeSubject,String status,UUID executionId,String result,String notes) {}
    record EvidencePage(List<EvidenceAssignment> items,UUID nextCursor) { public EvidencePage { items=List.copyOf(items); } }
    Page requirementCases(TrustedRequestContext actor,ProjectRef project,UUID requirementId,UUID after,int limit);
    Summary requirementCaseSummary(TrustedRequestContext actor,ProjectRef project,UUID requirementId,long requirementVersion);
    ReleaseEvidence releaseEvidence(TrustedRequestContext actor,ProjectRef project,UUID releaseId,UUID requirementId,long requirementVersion);
    EvidencePage releaseEvidenceAssignments(TrustedRequestContext actor,ProjectRef project,UUID releaseId,UUID requirementId,long requirementVersion,UUID after,int limit);
}
