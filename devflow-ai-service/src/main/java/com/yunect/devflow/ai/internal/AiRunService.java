package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.Instant;
import java.util.Objects;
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
        access.requireAccess(context, request.project(), ProjectAction.VIEW);
        request.sources().forEach(source -> sourceAccess.requireAccess(context, request.project(), source));
        var run = new AiRun(UUID.randomUUID(), request, context.subject(), Instant.now(), AiRunStatus.PENDING);
        store.insert(run);
        return run;
    }
    public Optional<AiRun> find(TrustedRequestContext context, UUID id) {
        var run = store.find(id);
        run.ifPresent(value -> {
            access.requireAccess(context, value.request().project(), ProjectAction.VIEW);
            value.request().sources().forEach(source -> sourceAccess.requireAccess(context, value.request().project(), source));
        });
        return run;
    }
    public Optional<String> findResult(TrustedRequestContext context, UUID id) {
        return find(context, id)
                .filter(run -> run.status() == AiRunStatus.SUCCEEDED)
                .flatMap(run -> store.findResult(run.id()));
    }
}
