package com.yunect.devflow.app;

import com.yunect.devflow.attachment.internal.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.nio.file.Path;
import java.util.*;
import org.springframework.core.env.Environment;
import org.yunect.foundation.file.FileUpload;

final class TenantScopedRequirementAttachments implements RequirementAttachmentOperations {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final RequirementReadPort requirements;
    private final Path root;
    private final long limit;

    TenantScopedRequirementAttachments(
            TenantModuleDataSources sources,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            Environment env) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.requirements = Objects.requireNonNull(requirements);
        var storage = AttachmentStorageSettings.from(env);
        root = storage.root();
        limit = storage.maxBytes();
    }

    private RequirementAttachmentOperations service(TrustedRequestContext a, ProjectRef p) {
        Objects.requireNonNull(p);
        return new RequirementAttachmentService(
                sources.require(a, p.tenantId(), "attachments"), root, limit, access, requirements::getVersion, false);
    }

    public UUID upload(TrustedRequestContext a, ProjectRef p, UUID id, UUID r, long v, FileUpload file) {
        return service(a, p).upload(a, p, id, r, v, file);
    }

    public RequirementAttachmentService.Download open(TrustedRequestContext a, ProjectRef p, UUID id) {
        return service(a, p).open(a, p, id);
    }

    public RequirementAttachmentService.AttachmentPage list(
            TrustedRequestContext a, ProjectRef p, UUID r, long v, UUID after, int limit) {
        return service(a, p).list(a, p, r, v, after, limit);
    }

    public RequirementAttachmentService.PendingPage pending(TrustedRequestContext a, ProjectRef p, UUID r, long v) {
        return service(a, p).pending(a, p, r, v);
    }

    public void delete(TrustedRequestContext a, ProjectRef p, UUID id, UUID request) {
        service(a, p).delete(a, p, id, request);
    }

    public void cancelPending(TrustedRequestContext a, ProjectRef p, UUID id) {
        service(a, p).cancelPending(a, p, id);
    }
}
