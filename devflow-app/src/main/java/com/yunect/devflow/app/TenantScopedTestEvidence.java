package com.yunect.devflow.app;

import com.yunect.devflow.attachment.internal.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.test.api.TestExecutionReadPort;
import java.nio.file.Path;
import java.util.*;
import org.springframework.core.env.Environment;
import org.yunect.foundation.file.FileUpload;

final class TenantScopedTestEvidence implements TestExecutionEvidenceOperations {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final TestExecutionReadPort executions;
    private final Path root;
    private final long limit;

    TenantScopedTestEvidence(
            TenantModuleDataSources sources,
            ProjectAccessPort access,
            TestExecutionReadPort executions,
            Environment env) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.executions = Objects.requireNonNull(executions);
        var storage = AttachmentStorageSettings.from(env);
        root = storage.root();
        limit = storage.maxBytes();
    }

    private TestExecutionEvidenceOperations service(TrustedRequestContext a, ProjectRef p) {
        Objects.requireNonNull(p);
        return new TestExecutionEvidenceService(
                sources.require(a, p.tenantId(), "attachments"),
                root,
                limit,
                access,
                (actor, project, c, e) -> executions.getExecution(actor, project, c, e),
                false);
    }

    public UUID upload(TrustedRequestContext a, ProjectRef p, UUID id, UUID c, UUID e, FileUpload file) {
        return service(a, p).upload(a, p, id, c, e, file);
    }

    public TestExecutionEvidenceService.Download open(TrustedRequestContext a, ProjectRef p, UUID id) {
        return service(a, p).open(a, p, id);
    }

    public TestExecutionEvidenceService.Page list(
            TrustedRequestContext a, ProjectRef p, UUID c, UUID e, UUID after, int limit) {
        return service(a, p).list(a, p, c, e, after, limit);
    }

    public TestExecutionEvidenceService.PendingPage pending(TrustedRequestContext a, ProjectRef p, UUID c, UUID e) {
        return service(a, p).pending(a, p, c, e);
    }

    public void delete(TrustedRequestContext a, ProjectRef p, UUID id, UUID request) {
        service(a, p).delete(a, p, id, request);
    }

    public void cancelPending(TrustedRequestContext a, ProjectRef p, UUID id) {
        service(a, p).cancelPending(a, p, id);
    }
}
