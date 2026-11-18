package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.Objects;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class AiRunService {
    private final ProjectAccessPort access;
    private final AiRunStore store;
    private final SourceAccessPort sourceAccess;
    public AiRunService(ProjectAccessPort access, AiRunStore store, SourceAccessPort sourceAccess) {
        this.access = Objects.requireNonNull(access);
        this.store = Objects.requireNonNull(store);
        this.sourceAccess = Objects.requireNonNull(sourceAccess);
    }
    public AiRun create(TrustedRequestContext context, AiRunRequest request) {
        return create(context, request, UUID.randomUUID());
    }
    public AiRun create(TrustedRequestContext context, AiRunRequest request, UUID id) {
        Objects.requireNonNull(id, "run id is required");
        access.requireAccess(context, request.project(), ProjectAction.VIEW);
        request.sources().forEach(source -> sourceAccess.requireAccess(context, request.project(), source));
        var previous = store.find(id);
        if (previous.isPresent()) return requireSameRequest(previous.get(), context, request);
        var run = new AiRun(id, request, context.subject(), Instant.now(), AiRunStatus.PENDING);
        try { store.insert(run); return run; }
        catch (RuntimeException error) {
            var concurrent = store.find(id);
            if (concurrent.isPresent()) return requireSameRequest(concurrent.get(), context, request);
            throw error;
        }
    }
    private AiRun requireSameRequest(AiRun existing, TrustedRequestContext context, AiRunRequest request) {
        if (!existing.request().equals(request) || !existing.requestedBy().issuer().equals(context.subject().issuer())
                || !existing.requestedBy().subject().equals(context.subject().subject())) throw new AiRunConflictException();
        return existing;
    }
    public Optional<AiRun> find(TrustedRequestContext context, UUID id) {
        var run = store.find(id);
        run.ifPresent(value -> {
            access.requireAccess(context, value.request().project(), ProjectAction.VIEW);
            value.request().sources().forEach(source -> sourceAccess.requireAccess(context, value.request().project(), source));
        });
        return run;
    }
    public List<AiRun> recentMine(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var runs = store.recentMine(project, context.subject());
        runs.forEach(run -> run.request().sources().forEach(source -> sourceAccess.requireAccess(context, project, source)));
        return runs;
    }
    public Optional<String> findResult(TrustedRequestContext context, UUID id) {
        return find(context, id)
                .filter(run -> run.status() == AiRunStatus.SUCCEEDED)
                .flatMap(run -> store.findResult(run.id()));
    }
}
