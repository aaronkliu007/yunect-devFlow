package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.personal.api.PersonalWorkOrderPort;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

/** Aggregates only through module ports and rechecks access for each project. */
@RestController
@RequestMapping("/api/v1/my/work-items")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class PersonalPortfolioController {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalPortfolioController.class);
    private static final int MAX_PAGES = 20, PAGE_SIZE = 100, MAX_ITEMS = 10000;
    private final OidcContextFactory identities;
    private final ProjectContextFactory contexts;
    private final TenantMembershipDirectoryPort memberships;
    private final ProjectDirectoryPort projects;
    private final ProjectInvitationPort invitations;
    private final WorkItemQueryService workItems;
    private final Optional<DeferredWorkPort> deferred;
    private final Optional<PersonalWorkOrderPort> orders;
    private final ProjectIterationService iterations;
    private final Optional<WorkItemAcknowledgementPort> acknowledgements;
    private final Optional<WorkItemReturnPort> returns;
    private final Optional<WorkItemDependencyReadPort> dependencies;
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems, Optional<DeferredWorkPort> deferred, Optional<PersonalWorkOrderPort> orders, ProjectIterationService iterations) {
        this(identities,contexts,memberships,projects,invitations,workItems,deferred,orders,iterations,Optional.empty());
    }
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems, Optional<DeferredWorkPort> deferred, Optional<PersonalWorkOrderPort> orders, ProjectIterationService iterations, Optional<WorkItemAcknowledgementPort> acknowledgements) {
        this(identities,contexts,memberships,projects,invitations,workItems,deferred,orders,iterations,acknowledgements,Optional.empty());
    }
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems, Optional<DeferredWorkPort> deferred, Optional<PersonalWorkOrderPort> orders, ProjectIterationService iterations, Optional<WorkItemAcknowledgementPort> acknowledgements, Optional<WorkItemReturnPort> returns) {
        this(identities,contexts,memberships,projects,invitations,workItems,deferred,orders,iterations,acknowledgements,returns,Optional.empty());
    }
    @org.springframework.beans.factory.annotation.Autowired
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems, Optional<DeferredWorkPort> deferred, Optional<PersonalWorkOrderPort> orders, ProjectIterationService iterations, Optional<WorkItemAcknowledgementPort> acknowledgements, Optional<WorkItemReturnPort> returns, Optional<WorkItemDependencyReadPort> dependencies) {
        this.identities = identities; this.contexts = contexts; this.memberships = memberships;
        this.projects = projects; this.invitations = invitations; this.workItems = workItems; this.deferred=deferred;this.orders=orders;this.iterations=iterations;this.acknowledgements=acknowledgements;this.returns=returns;this.dependencies=dependencies;
    }
    public record Entry(ProjectSummary project, WorkItemView item, WorkItemPriority priority, java.time.LocalDate dueDate, Boolean deferred, Integer manualRank, String blockReason, UUID iterationId, String iterationName, boolean iterationAvailable, Boolean acknowledged, java.time.LocalDate handoffExpectedBy, String handoffKind, Boolean handoffAvailable,WorkItemDependencyReadPort.Summary dependency,Long publicNumber,java.time.LocalDate deferredResumeOn,WorkItemDetailsService.Severity severity,boolean severityAvailable) {
        public Entry(ProjectSummary project, WorkItemView item, WorkItemPriority priority, java.time.LocalDate dueDate, Boolean deferred, Integer manualRank){this(project,item,priority,dueDate,deferred,manualRank,null,null,null,false,null,null,null,null,null,null,null,null,false);}
    }
    public record Result(List<Entry> items, boolean incomplete, boolean deferredIncomplete, Long orderRevision, boolean orderIncomplete, boolean acknowledgementIncomplete, boolean handoffIncomplete, UUID nextCursor) { public Result { items = List.copyOf(items); } public Result(List<Entry> items,boolean incomplete,boolean deferredIncomplete,Long orderRevision,boolean orderIncomplete){this(items,incomplete,deferredIncomplete,orderRevision,orderIncomplete,false,false,null);} }
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth,@RequestParam(required=false) String tenant,@RequestParam(required=false) String project,@RequestParam(required=false) UUID before,@RequestParam(required=false) String keyword) {
        if ((tenant==null)!=(project==null)) throw new IllegalArgumentException("tenant and project must be supplied together");
        if (before!=null && tenant==null) throw new IllegalArgumentException("cursor requires a project");
        if (keyword!=null && (tenant==null || keyword.isBlank() || keyword.strip().length()>120)) throw new IllegalArgumentException("keyword requires a project and must not be blank");
        return ApiResponse.success(collect(auth,tenant==null?null:new ProjectRef(new TenantId(tenant),project),before,keyword==null?null:keyword.strip()));
    }
    Result collect(JwtAuthenticationToken auth) { return collect(auth,null); }
    Result collect(JwtAuthenticationToken auth,ProjectRef scope) { return collect(auth,scope,null); }
    Result collect(JwtAuthenticationToken auth,ProjectRef scope,UUID before) { return collect(auth,scope,before,null); }
    Result collect(JwtAuthenticationToken auth,ProjectRef scope,UUID before,String keyword) { return collect(auth,scope,before,keyword,true); }
    Map<TenantId,Set<ProjectRef>> projectHints(JwtAuthenticationToken auth,List<ProjectRef> candidates) {
        var hints=new HashMap<TenantId,Set<ProjectRef>>();var groups=new LinkedHashMap<TenantId,List<ProjectRef>>();
        for(var project:candidates)groups.computeIfAbsent(project.tenantId(),ignored->new ArrayList<>()).add(project);
        for(var group:groups.entrySet()){
            var projects=group.getValue();if(projects.size()<2)continue;
            try{var hint=workItems.personalProjectHints(contexts.forProject(auth,projects.getFirst()),projects);
                if(hint!=null && hint.projects()!=null && new HashSet<>(projects).containsAll(hint.projects()))hints.put(group.getKey(),Set.copyOf(hint.projects()));
            }catch(RuntimeException unavailable){LOG.debug("Personal project hints unavailable; using per-project queries");}
        }
        return hints;
    }
    Result collect(JwtAuthenticationToken auth,ProjectRef scope,UUID before,String keyword,boolean includeOrder) {
        var actor = identities.authenticatedSubject(auth);
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        if(scope!=null) projects.get(contexts.forProject(auth,scope),scope);
        var discovery = scope==null ? PersonalProjectDiscovery.discover(auth, identities, memberships, projects, invitations) : new PersonalProjectDiscovery.Result(List.of(scope),false);
        boolean incomplete = discovery.incomplete();
        boolean deferredIncomplete = false;
        boolean acknowledgementIncomplete = false;
        boolean handoffIncomplete = false;
        UUID nextCursor = null;
        var result = new ArrayList<Entry>();
        var hints = scope == null ? projectHints(auth,discovery.projects()) : Map.<TenantId,Set<ProjectRef>>of();
        if(scope==null){
            var skipped=new LinkedHashMap<TenantId,List<ProjectRef>>();
            for(var ref:discovery.projects()){var tenantHints=hints.get(ref.tenantId());if(tenantHints!=null && !tenantHints.contains(ref))skipped.computeIfAbsent(ref.tenantId(),ignored->new ArrayList<>()).add(ref);}
            for(var group:skipped.entrySet())try{
                var refs=group.getValue();for(int start=0;start<refs.size();start+=200){var batch=refs.subList(start,Math.min(start+200,refs.size()));projects.requireVisibleAll(contexts.forProject(auth,batch.getFirst()),batch);}
            }catch(RuntimeException unavailable){hints.remove(group.getKey());LOG.debug("Skipped project check unavailable; using per-project queries");}
        }
        for (var project : discovery.projects()) {
            // Negative hints skip the detailed query only after the visibility check above.
            var tenantHints = hints.get(project.tenantId());
            if (tenantHints != null && !tenantHints.contains(project)) continue;
            var projectRows = new ArrayList<PersonalWorkPage.Entry>();
            try {
                var context = contexts.forProject(auth, project);
                var summary = projects.get(context, project);
                UUID cursor = before, projectNextCursor = null;
                var seenItems = new HashSet<UUID>(); var seenCursors = new HashSet<UUID>();
                if (before != null) seenCursors.add(before);
                for (int pageNo = 0; pageNo < (scope == null ? MAX_PAGES : 1); pageNo++) {
                    var page = keyword==null ? workItems.personalWorkPage(context, project, cursor, PAGE_SIZE) : workItems.searchPersonalWork(context, project, keyword, cursor, PAGE_SIZE);
                    for (var row : page.items()) {
                        if (!seenItems.add(row.item().id().value())) throw new IllegalStateException("duplicate work item in project pages");
                        projectRows.add(row);
                    }
                    if (page.nextCursor() == null) break;
                    if (page.items().isEmpty() || !seenCursors.add(page.nextCursor())) throw new IllegalStateException("invalid work item page cursor");
                    if (scope != null) { projectNextCursor = page.nextCursor(); break; }
                    if (pageNo == MAX_PAGES - 1) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
                // No rows can be disclosed for this project. Keep a final access check, but avoid
                // the additional recheck used to guard enrichment of non-empty results.
                if (projectRows.isEmpty()) {
                    projects.get(contexts.forProject(auth, project), project);
                    nextCursor = projectNextCursor;
                    continue;
                }
                var publicNumbers=new HashMap<UUID,Long>();
                try{for(int start=0;start<projectRows.size();start+=100){var ids=projectRows.subList(start,Math.min(start+100,projectRows.size())).stream().map(row->row.item().id().value()).toList();var values=workItems.publicNumbers(context,project,ids);if(values!=null)publicNumbers.putAll(values);}}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){publicNumbers.clear();LOG.warn("Personal work numbers unavailable: {}",failure.getClass().getSimpleName());}
                var iterationIds=projectRows.stream().map(PersonalWorkPage.Entry::iterationId).filter(Objects::nonNull).distinct().toList();var iterationValues=new HashMap<UUID,ProjectIteration>();
                try{for(int start=0;start<iterationIds.size();start+=100)iterationValues.putAll(iterations.batch(context,project,iterationIds.subList(start,Math.min(start+100,iterationIds.size()))));}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){iterationValues.clear();LOG.warn("Personal iteration lookup unavailable: {}",failure.getClass().getSimpleName());}
                projects.get(contexts.forProject(auth, project), project);
                Set<UUID> marked = new HashSet<>();var resumeDates=new HashMap<UUID,java.time.LocalDate>(); boolean marksAvailable=deferred.isPresent();
                if(marksAvailable){try{for(int start=0;start<projectRows.size();start+=100){var ids=projectRows.subList(start,Math.min(start+100,projectRows.size())).stream().map(item->item.item().id().value()).toList();var states=deferred.orElseThrow().states(actor,project.tenantId().value(),project.localId(),ids);if(states==null || states.entrySet().stream().anyMatch(e->e.getKey()==null || !ids.contains(e.getKey()) || e.getValue()==null))throw new IllegalStateException("invalid deferred states");marked.addAll(states.keySet());states.forEach((id,state)->{if(state.resumeOn()!=null)resumeDates.put(id,state.resumeOn());});}}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){marksAvailable=false;deferredIncomplete=true;LOG.warn("Personal work marks unavailable: {}",failure.getClass().getSimpleName());}}
                Map<UUID,WorkItemAcknowledgement> ackStates=new HashMap<>();boolean ackAvailable=acknowledgements.isPresent();
                if(ackAvailable){try{for(int start=0;start<projectRows.size();start+=100){var ids=projectRows.subList(start,Math.min(start+100,projectRows.size())).stream().map(row->row.item().id().value()).toList();var values=acknowledgements.orElseThrow().currentForAssignee(context,project,ids);if(values==null || values.entrySet().stream().anyMatch(entry->entry.getKey()==null || entry.getValue()==null || !ids.contains(entry.getKey())))throw new IllegalStateException("invalid assignment verification");ackStates.putAll(values);}}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){ackAvailable=false;acknowledgementIncomplete=true;incomplete=true;LOG.warn("Personal acknowledgement lookup unavailable: {}",failure.getClass().getSimpleName());}}
                // The acknowledgement lookup also verifies current assignment; without it the initial page may already be stale.
                if (acknowledgements.isPresent() && !ackAvailable) continue;
                Map<UUID,WorkItemReturnPort.HandoffSummary> handoffs=new HashMap<>();boolean handoffAvailable=returns.isPresent();
                if(returns.isPresent()){try{for(int start=0;start<projectRows.size();start+=100){var ids=projectRows.subList(start,Math.min(start+100,projectRows.size())).stream().map(row->row.item().id().value()).toList();handoffs.putAll(returns.orElseThrow().currentHandoffs(context,project,ids));}}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){handoffs.clear();handoffAvailable=false;handoffIncomplete=true;LOG.warn("Personal handoff lookup unavailable: {}",failure.getClass().getSimpleName());}}
                Map<UUID,WorkItemDependencyReadPort.Summary> dependencyValues=new HashMap<>();
                if(dependencies.isPresent()){try{var ids=new ArrayList<UUID>();for(var row:projectRows)if(!ackAvailable || ackStates.containsKey(row.item().id().value()))ids.add(row.item().id().value());for(int start=0;start<ids.size();start+=100){var batch=ids.subList(start,Math.min(start+100,ids.size()));var values=dependencies.orElseThrow().summary(context,project,batch);if(values==null||values.size()!=batch.size()||!values.keySet().containsAll(batch)||values.values().stream().anyMatch(v->v==null||v.total()<0||v.unfinished()<0||v.unknown()<0||(long)v.unfinished()+v.unknown()>v.total()))throw new IllegalStateException("invalid dependency summary");dependencyValues.putAll(values);}}catch(ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){dependencyValues.clear();LOG.warn("Personal dependency lookup unavailable: {}",failure.getClass().getSimpleName());}}
                projects.get(contexts.forProject(auth,project),project);
                var projectEntries = new ArrayList<Entry>();
                for (var item : projectRows) {
                    if(ackAvailable && !ackStates.containsKey(item.item().id().value()))continue;
                    if (result.size() + projectEntries.size() >= MAX_ITEMS) { incomplete = true; break; }
                    var currentIteration=iterationValues.get(item.iterationId());var handoff=handoffs.get(item.item().id().value());projectEntries.add(new Entry(summary, item.item(), item.priority(), item.dueDate(), marksAvailable?marked.contains(item.item().id().value()):null,null,item.blockReason(),item.iterationId(),currentIteration==null?null:currentIteration.name(),item.iterationId()==null || currentIteration!=null,ackAvailable?ackStates.get(item.item().id().value()).acknowledged():null,handoff==null?null:handoff.expectedResponseBy(),handoff==null?null:handoff.kind(),returns.isPresent()?handoffAvailable:null,dependencyValues.get(item.item().id().value()),publicNumbers.get(item.item().id().value()),marksAvailable?resumeDates.get(item.item().id().value()):null,item.severity(),item.severityAvailable()));
                }
                result.addAll(projectEntries);
                nextCursor = projectNextCursor;
                if (result.size() >= MAX_ITEMS) { incomplete = true; break; }
            } catch (ProjectAccessDeniedException | TenantAccessDeniedException | SecurityException denied) { if (scope != null) throw denied; LOG.warn("Personal portfolio project access denied"); incomplete = true; }
              catch (IllegalArgumentException invalid) { if (scope != null) throw invalid; LOG.warn("Personal portfolio project cursor invalid"); incomplete = true; }
              catch (RuntimeException failure) { LOG.warn("Personal portfolio project read failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        Long orderRevision=null;boolean orderIncomplete=false;
        if(includeOrder && orders.isPresent()){try{var order=orders.orElseThrow().get(actor);orderRevision=order.revision();var visible=new HashSet<PersonalWorkOrderPort.WorkKey>();for(var row:result)visible.add(new PersonalWorkOrderPort.WorkKey(row.project().project().tenantId().value(),row.project().project().localId(),row.item().id().value()));var ranks=new HashMap<PersonalWorkOrderPort.WorkKey,Integer>();for(var key:order.items())if(visible.contains(key))ranks.put(key,ranks.size());for(int i=0;i<result.size();i++){var row=result.get(i);var key=new PersonalWorkOrderPort.WorkKey(row.project().project().tenantId().value(),row.project().project().localId(),row.item().id().value());result.set(i,new Entry(row.project(),row.item(),row.priority(),row.dueDate(),row.deferred(),ranks.get(key),row.blockReason(),row.iterationId(),row.iterationName(),row.iterationAvailable(),row.acknowledged(),row.handoffExpectedBy(),row.handoffKind(),row.handoffAvailable(),row.dependency(),row.publicNumber(),row.deferredResumeOn(),row.severity(),row.severityAvailable()));}}catch(RuntimeException failure){orderIncomplete=true;LOG.warn("Personal work order unavailable: {}",failure.getClass().getSimpleName());}}
        // Revalidate after all projects and optional personal-order data have been read:
        // access may have changed while a later project was being processed.
        var denied=new HashSet<ProjectRef>();
        for(var ref:result.stream().map(row->row.project().project()).distinct().toList()) {
            try { projects.get(contexts.forProject(auth,ref),ref); }
            catch(RuntimeException failure) { if(scope!=null)throw failure;denied.add(ref); }
        }
        if(!denied.isEmpty()){result.removeIf(row->denied.contains(row.project().project()));incomplete=true;}
        return new Result(result, incomplete, deferredIncomplete,orderRevision,orderIncomplete,acknowledgementIncomplete,handoffIncomplete,nextCursor);
    }
}
