package com.yunect.devflow.test.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Recent actual executions by the current subject in one authorized project. */
public interface PersonalTestExecutionPort {
    record Entry(UUID id, UUID caseId, long caseVersion, String caseTitle, String result, LocalDateTime executedAt) {}
    record Page(List<Entry> items, boolean hasMore) { public Page { items=List.copyOf(items); } }
    Page recentOwnExecutions(TrustedRequestContext actor, ProjectRef project, int limit);
    TestHistoryPage<Entry> myExecutionsPage(TrustedRequestContext actor, ProjectRef project, String before, int limit);
    TestHistoryPage<Entry> myExecutionsPage(TrustedRequestContext actor, ProjectRef project, String before, int limit, String result);
    TestHistoryPage<Entry> myExecutionsPage(TrustedRequestContext actor, ProjectRef project, String before, int limit, String result, String keyword);
}
