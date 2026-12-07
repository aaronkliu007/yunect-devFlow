package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.Objects;
import java.util.UUID;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;

public final class RequirementService implements RequirementManagementPort {
    private final ProjectAccessPort access;
    private final JdbcRequirementStore store;
    public RequirementService(ProjectAccessPort access, JdbcRequirementStore store) {
        this.access = Objects.requireNonNull(access); this.store = Objects.requireNonNull(store);
    }
    @Override public long publicNumber(TrustedRequestContext actor,ProjectRef project,UUID id){access.requireAccess(actor,project,ProjectAction.VIEW);long result=store.publicNumber(project,id);access.requireAccess(actor,project,ProjectAction.VIEW);return result;}
    @Override public java.util.Map<UUID,Long> publicNumbers(TrustedRequestContext actor,ProjectRef project,List<UUID> ids){access.requireAccess(actor,project,ProjectAction.VIEW);var result=store.publicNumbers(project,ids);access.requireAccess(actor,project,ProjectAction.VIEW);return result;}
    @Override public UUID findByPublicNumber(TrustedRequestContext actor,ProjectRef project,long number){access.requireAccess(actor,project,ProjectAction.VIEW);var result=store.findByPublicNumber(project,number);access.requireAccess(actor,project,ProjectAction.VIEW);return result;}
    public RequirementVersion create(TrustedRequestContext context, UUID id, ProjectRef project, String title, String description) {
        access.requireAccess(context, project, ProjectAction.EDIT_REQUIREMENT);
        var requested = new RequirementVersion(id, project, 1, title, description);
        try { return store.create(requested); }
        catch (DuplicateKeyException duplicate) {
            try {
                var existing = store.get(project, id, 1);
                if (existing.equals(requested)) return existing;
            } catch (IllegalArgumentException notVisible) { throw new RequirementConflictException(); }
            throw new RequirementConflictException();
        }
    }
    public RequirementVersion revise(TrustedRequestContext context, UUID id, ProjectRef project, long previousVersion, String title, String description) {
        access.requireAccess(context, project, ProjectAction.EDIT_REQUIREMENT);
        return store.revise(new RequirementVersion(id, project, Math.addExact(previousVersion, 1), title, description), previousVersion);
    }
    public RequirementVersion appendConclusion(TrustedRequestContext context, ProjectRef project, UUID id, long previousVersion, String body, String source, UUID requestId) {
        access.requireAccess(context, project, ProjectAction.EDIT_REQUIREMENT);
        if (previousVersion < 1 || requestId == null || body == null || body.isBlank() || source == null || source.length() > 500) throw new IllegalArgumentException("invalid conclusion");
        return store.appendConclusion(project, id, previousVersion, body.trim(), source.trim(), context.subject(), requestId);
    }
    public RequirementConclusionPage conclusions(TrustedRequestContext context, ProjectRef project, UUID id, Long before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (limit < 1 || limit > 100 || (before != null && before < 1)) throw new IllegalArgumentException("invalid conclusion cursor or limit");
        var rows = store.conclusions(project, id, before, limit + 1);
        var items = rows.subList(0, Math.min(limit, rows.size()));
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new RequirementConclusionPage(items, rows.size() > limit ? items.getLast().version() : null);
    }
    public RequirementVersion getVersion(TrustedRequestContext context, ProjectRef project, UUID id, long version) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = store.get(project, id, version);
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }
    @Override public RequirementVersion getCurrent(TrustedRequestContext context, ProjectRef project, UUID id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = store.current(project, id);
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }
    public List<RequirementVersion> list(TrustedRequestContext context, ProjectRef project) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = store.list(project);
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }
    public RequirementPage listPage(TrustedRequestContext context, ProjectRef project, String after, int limit) {
        return searchPage(context, project, after, limit, "");
    }
    @Override public RequirementPage searchPage(TrustedRequestContext context, ProjectRef project, String after, int limit, String keyword) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("limit must be between 1 and 100");
        var query = keyword == null ? "" : keyword.trim();
        if (query.length() > 120) throw new IllegalArgumentException("keyword is too long");
        var cursor = after == null ? null : UUID.fromString(after);
        var rows = store.listPage(project, cursor, limit + 1, query);
        var items = rows.subList(0, Math.min(limit, rows.size()));
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new RequirementPage(items, rows.size() > limit ? items.getLast().id().toString() : null);
    }
    public List<RequirementVersion> history(TrustedRequestContext context, ProjectRef project, UUID id) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = store.history(project, id);
        access.requireAccess(context, project, ProjectAction.VIEW);
        return result;
    }
    public RequirementHistoryPage historyPage(TrustedRequestContext context, ProjectRef project, UUID id, Long before, int limit) {
        access.requireAccess(context, project, ProjectAction.VIEW);
        if (limit < 1 || limit > 100 || (before != null && before < 1)) throw new IllegalArgumentException("invalid history cursor or limit");
        var rows = store.historyPage(project, id, before, limit + 1);
        var items = rows.subList(0, Math.min(limit, rows.size()));
        access.requireAccess(context, project, ProjectAction.VIEW);
        return new RequirementHistoryPage(items, rows.size() > limit ? items.getLast().version() : null);
    }
}
