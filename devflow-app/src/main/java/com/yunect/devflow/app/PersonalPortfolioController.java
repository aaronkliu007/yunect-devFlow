package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.personal.api.PersonalWorkOrderPort;
import com.yunect.devflow.security.oidc.OidcContextFactory;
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
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems, Optional<DeferredWorkPort> deferred, Optional<PersonalWorkOrderPort> orders, ProjectIterationService iterations) {
        this(identities,contexts,memberships,projects,invitations,workItems,deferred,orders,iterations,Optional.empty());
    }
    @org.springframework.beans.factory.annotation.Autowired
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems, Optional<DeferredWorkPort> deferred, Optional<PersonalWorkOrderPort> orders, ProjectIterationService iterations, Optional<WorkItemAcknowledgementPort> acknowledgements) {
        this.identities = identities; this.contexts = contexts; this.memberships = memberships;
        this.projects = projects; this.invitations = invitations; this.workItems = workItems; this.deferred=deferred;this.orders=orders;this.iterations=iterations;this.acknowledgements=acknowledgements;
    }
    public record Entry(ProjectSummary project, WorkItemView item, WorkItemPriority priority, java.time.LocalDate dueDate, Boolean deferred, Integer manualRank, String blockReason, UUID iterationId, String iterationName, boolean iterationAvailable, Boolean acknowledged) {
        public Entry(ProjectSummary project, WorkItemView item, WorkItemPriority priority, java.time.LocalDate dueDate, Boolean deferred, Integer manualRank){this(project,item,priority,dueDate,deferred,manualRank,null,null,null,false,null);}
    }
    public record Result(List<Entry> items, boolean incomplete, boolean deferredIncomplete, Long orderRevision, boolean orderIncomplete, boolean acknowledgementIncomplete) { public Result { items = List.copyOf(items); } public Result(List<Entry> items,boolean incomplete,boolean deferredIncomplete,Long orderRevision,boolean orderIncomplete){this(items,incomplete,deferredIncomplete,orderRevision,orderIncomplete,false);} }
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth) { return ApiResponse.success(collect(auth)); }
    Result collect(JwtAuthenticationToken auth) {
        var actor = identities.authenticatedSubject(auth);
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        var discovery = PersonalProjectDiscovery.discover(auth, identities, memberships, projects, invitations);
        boolean incomplete = discovery.incomplete();
        boolean deferredIncomplete = false;
        boolean acknowledgementIncomplete = false;
        var result = new ArrayList<Entry>();
        for (var project : discovery.projects()) {
            var projectRows = new ArrayList<PersonalWorkPage.Entry>();
            try {
                var context = contexts.forProject(auth, project);
                var summary = projects.get(context, project);
                UUID cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = workItems.personalWorkPage(context, project, cursor, PAGE_SIZE);
                    projectRows.addAll(page.items());
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
                var iterationIds=projectRows.stream().map(PersonalWorkPage.Entry::iterationId).filter(Objects::nonNull).distinct().toList();var iterationValues=new HashMap<UUID,ProjectIteration>();
                try{for(int start=0;start<iterationIds.size();start+=100)iterationValues.putAll(iterations.batch(context,project,iterationIds.subList(start,Math.min(start+100,iterationIds.size()))));}catch(RuntimeException failure){iterationValues.clear();LOG.warn("Personal iteration lookup unavailable: {}",failure.getClass().getSimpleName());}
                projects.get(contexts.forProject(auth, project), project);
                Set<UUID> marked = new HashSet<>(); boolean marksAvailable=deferred.isPresent();
                if(marksAvailable){try{for(int start=0;start<projectRows.size();start+=100){var ids=projectRows.subList(start,Math.min(start+100,projectRows.size())).stream().map(item->item.item().id().value()).toList();marked.addAll(deferred.orElseThrow().find(actor,project.tenantId().value(),project.localId(),ids));}}catch(RuntimeException failure){marksAvailable=false;deferredIncomplete=true;LOG.warn("Personal work marks unavailable: {}",failure.getClass().getSimpleName());}}
                Map<UUID,WorkItemAcknowledgement> ackStates=new HashMap<>();boolean ackAvailable=acknowledgements.isPresent();
                if(ackAvailable){try{for(int start=0;start<projectRows.size();start+=100){var ids=projectRows.subList(start,Math.min(start+100,projectRows.size())).stream().map(row->row.item().id().value()).toList();ackStates.putAll(acknowledgements.orElseThrow().currentForAssignee(context,project,ids));}}catch(ProjectAccessDeniedException | SecurityException denied){throw denied;}catch(RuntimeException failure){ackAvailable=false;acknowledgementIncomplete=true;LOG.warn("Personal acknowledgement lookup unavailable: {}",failure.getClass().getSimpleName());}}
                projects.get(contexts.forProject(auth,project),project);
                for (var item : projectRows) {
                    if(ackAvailable && !ackStates.containsKey(item.item().id().value()))continue;
                    if (result.size() >= MAX_ITEMS) { incomplete = true; break; }
                    var currentIteration=iterationValues.get(item.iterationId());result.add(new Entry(summary, item.item(), item.priority(), item.dueDate(), marksAvailable?marked.contains(item.item().id().value()):null,null,item.blockReason(),item.iterationId(),currentIteration==null?null:currentIteration.name(),item.iterationId()==null || currentIteration!=null,ackAvailable?ackStates.get(item.item().id().value()).acknowledged():null));
                }
                if (result.size() >= MAX_ITEMS) { incomplete = true; break; }
            } catch (RuntimeException failure) { LOG.warn("Personal portfolio project read failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        Long orderRevision=null;boolean orderIncomplete=false;
        if(orders.isPresent()){try{var order=orders.orElseThrow().get(actor);orderRevision=order.revision();var visible=new HashSet<PersonalWorkOrderPort.WorkKey>();for(var row:result)visible.add(new PersonalWorkOrderPort.WorkKey(row.project().project().tenantId().value(),row.project().project().localId(),row.item().id().value()));var ranks=new HashMap<PersonalWorkOrderPort.WorkKey,Integer>();for(var key:order.items())if(visible.contains(key))ranks.put(key,ranks.size());for(int i=0;i<result.size();i++){var row=result.get(i);var key=new PersonalWorkOrderPort.WorkKey(row.project().project().tenantId().value(),row.project().project().localId(),row.item().id().value());result.set(i,new Entry(row.project(),row.item(),row.priority(),row.dueDate(),row.deferred(),ranks.get(key),row.blockReason(),row.iterationId(),row.iterationName(),row.iterationAvailable(),row.acknowledged()));}}catch(RuntimeException failure){orderIncomplete=true;LOG.warn("Personal work order unavailable: {}",failure.getClass().getSimpleName());}}
        return new Result(result, incomplete, deferredIncomplete,orderRevision,orderIncomplete,acknowledgementIncomplete);
    }
}
