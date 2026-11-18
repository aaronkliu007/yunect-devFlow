package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AiRunServiceTest {
    private final SubjectRef user = new SubjectRef("issuer", "user", true);
    private final ProjectRef project = new ProjectRef(new TenantId("a"), "p1");
    private final TrustedRequestContext context = new TrustedRequestContext(user, new TenantId("a"), "req-1");
    private final InMemoryProjectAccessService access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
    private final InMemoryAiRunStore store = new InMemoryAiRunStore();
    private boolean sourceAllowed = true;
    private final AiRunService service = new AiRunService(access, store, (ctx, project, source) -> {
        if (!sourceAllowed) throw new SecurityException("source access denied");
    });
    private final AiRunRequest request = new AiRunRequest(project, "requirements-check", List.of(new SourceReference("requirement", "r1", "v1")));

    @Test void unauthorizedRequestNeverCreatesRun() {
        assertThrows(ProjectAccessDeniedException.class, () -> service.create(context, request));
        assertEquals(0, store.count());
    }

    @Test void authorizedRequestCreatesPendingRunAndRechecksReadAccess() {
        access.grant(user, project, Set.of(ProjectAction.VIEW));
        var run = service.create(context, request);
        assertEquals(AiRunStatus.PENDING, run.status());
        assertEquals(request, service.find(context, run.id()).orElseThrow().request());
        var other = new TrustedRequestContext(user, new TenantId("b"), "req-2");
        assertThrows(RuntimeException.class, () -> service.find(other, run.id()));
        sourceAllowed = false;
        assertThrows(SecurityException.class, () -> service.find(context, run.id()));
    }

    @Test void inaccessibleSourceNeverCreatesRun() {
        access.grant(user, project, Set.of(ProjectAction.VIEW));
        sourceAllowed = false;
        assertThrows(SecurityException.class, () -> service.create(context, request));
        assertEquals(0, store.count());
    }

    @Test void reusingRunIdWithSameRequestIsIdempotent() {
        access.grant(user, project, Set.of(ProjectAction.VIEW));
        var id = UUID.randomUUID();
        var first = service.create(context, request, id);
        assertEquals(first, service.create(context, request, id));
        var changed = new AiRunRequest(project, "acceptance-draft", request.sources());
        assertThrows(RuntimeException.class, () -> service.create(context, changed, id));
        assertEquals(1, store.count());
    }

    @Test void historyIncludesOnlyOwnProjectRunsAndRechecksSourceAccess() {
        access.grant(user, project, Set.of(ProjectAction.VIEW));
        var run = service.create(context, request);
        assertEquals(List.of(run), service.recentMine(context, project));
        var other = new SubjectRef("issuer", "other", true);
        access.grant(other, project, Set.of(ProjectAction.VIEW));
        assertTrue(service.recentMine(new TrustedRequestContext(other, new TenantId("a"), "r"), project).isEmpty());
        sourceAllowed = false;
        assertThrows(SecurityException.class, () -> service.recentMine(context, project));
    }
}
