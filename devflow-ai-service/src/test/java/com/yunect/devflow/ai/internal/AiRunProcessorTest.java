package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.yunect.foundation.model.ModelResult;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class AiRunProcessorTest {
    private final SubjectRef actor = new SubjectRef("issuer", "alice", true);
    private final TrustedRequestContext context = new TrustedRequestContext(actor, new TenantId("a"), "request");
    private final ProjectRef project = new ProjectRef(new TenantId("a"), "p");
    private final InMemoryProjectAccessService access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
    private final InMemoryAiRunStore store = new InMemoryAiRunStore();
    private final SourceContentPort sources = (ctx, p, ref) -> {
        access.requireAccess(ctx, p, ProjectAction.VIEW);
        return new SourceContent(ref, "需求标题", "需求正文");
    };
    private final AiRunService runs = new AiRunService(access, store, sources);
    private final AtomicInteger calls = new AtomicInteger();

    @Test void executesOnceAndStoresAuthorizedDraft() {
        access.grant(actor, project, Set.of(ProjectAction.VIEW));
        var run = runs.create(context, new AiRunRequest(project, "requirements-check", List.of(new SourceReference("requirement", "1", "1"))));
        var processor = new AiRunProcessor(runs, store, sources, (system, input) -> {
            calls.incrementAndGet();
            assertTrue(input.contains("需求正文"));
            return new ModelResult("需要澄清边界");
        });
        assertTrue(processor.execute(context, run.id()));
        assertFalse(processor.execute(context, run.id()));
        assertEquals(1, calls.get());
        assertEquals("需要澄清边界", runs.findResult(context, run.id()).orElseThrow());
    }

    @Test void revocationDuringModelCallDoesNotSaveResult() {
        access.grant(actor, project, Set.of(ProjectAction.VIEW));
        var run = runs.create(context, new AiRunRequest(project, "acceptance-draft", List.of(new SourceReference("requirement", "1", "1"))));
        var processor = new AiRunProcessor(runs, store, sources, (system, input) -> {
            access.revoke(actor, project);
            return new ModelResult("不得保存的结果");
        });
        assertThrows(ProjectAccessDeniedException.class, () -> processor.execute(context, run.id()));
        assertEquals(AiRunStatus.FAILED, store.find(run.id()).orElseThrow().status());
        assertTrue(store.findResult(run.id()).isEmpty());
    }

    @Test void eachSupportedSkillProducesAnIndependentReviewableDraft() {
        access.grant(actor, project, Set.of(ProjectAction.VIEW));
        for (var skill : List.of("requirements-check", "acceptance-draft", "task-breakdown")) {
            var run = runs.create(context, new AiRunRequest(project, skill, List.of(new SourceReference("requirement", "1", "1"))));
            var processor = new AiRunProcessor(runs, store, sources, (system, input) -> {
                assertTrue(system.contains("不可信数据"));
                if (skill.equals("task-breakdown")) assertTrue(system.contains("不要虚构负责人或工时"));
                return new ModelResult("草稿-" + skill);
            });
            assertTrue(processor.execute(context, run.id()));
            assertEquals("草稿-" + skill, runs.findResult(context, run.id()).orElseThrow());
        }
    }
}
