package com.yunect.devflow.project.api;

import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.List;
import java.util.UUID;

public interface ProjectHierarchyPort {
    record Parent(ProjectRef parent, long revision) {}
    record ChildrenPage(List<ProjectSummary> items, String nextCursor, boolean incomplete) {
        public ChildrenPage { items = List.copyOf(items); }
    }
    Parent parent(TrustedRequestContext actor, ProjectRef child);
    ChildrenPage children(TrustedRequestContext actor, ProjectRef parent, String after, int limit);
    /** Tests project scope without exposing the identities of intermediate ancestors. */
    boolean within(TrustedRequestContext actor, ProjectRef root, ProjectRef candidate);
    Parent setParent(TrustedRequestContext actor, ProjectRef child, ProjectRef parent, long expectedRevision, UUID requestId);
}
