package com.yunect.devflow.app;

import com.yunect.devflow.attachment.internal.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.workitem.api.*;
import java.nio.file.Path;
import java.util.*;
import org.springframework.core.env.Environment;
import org.yunect.foundation.file.FileUpload;

final class TenantScopedWorkItemAttachments implements WorkItemAttachmentOperations {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    private final WorkItemQueryService items;
    private final Path root;
    private final long limit;

    TenantScopedWorkItemAttachments(
            TenantModuleDataSources sources, ProjectAccessPort access, WorkItemQueryService items, Environment env) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
        this.items = Objects.requireNonNull(items);
        var storage = AttachmentStorageSettings.from(env);
        root = storage.root();
        limit = storage.maxBytes();
    }

    private WorkItemAttachmentOperations service(TrustedRequestContext a, ProjectRef p) {
        Objects.requireNonNull(p);
        return new WorkItemAttachmentService(
                sources.require(a, p.tenantId(), "attachments"),
                root,
                limit,
                access,
                (actor, project, id) -> items.get(actor, project, new WorkItemId(id)),
                false);
    }

    public UUID upload(TrustedRequestContext a, ProjectRef p, UUID id, UUID item, FileUpload file) {
        return service(a, p).upload(a, p, id, item, file);
    }

    public WorkItemAttachmentService.Download open(TrustedRequestContext a, ProjectRef p, UUID id) {
        return service(a, p).open(a, p, id);
    }

    public WorkItemAttachmentService.Page list(
            TrustedRequestContext a, ProjectRef p, UUID item, UUID after, int limit) {
        return service(a, p).list(a, p, item, after, limit);
    }

    public WorkItemAttachmentService.PendingPage pending(TrustedRequestContext a, ProjectRef p, UUID item) {
        return service(a, p).pending(a, p, item);
    }

    public void delete(TrustedRequestContext a, ProjectRef p, UUID id, UUID request) {
        service(a, p).delete(a, p, id, request);
    }

    public void cancelPending(TrustedRequestContext a, ProjectRef p, UUID id) {
        service(a, p).cancelPending(a, p, id);
    }
}
